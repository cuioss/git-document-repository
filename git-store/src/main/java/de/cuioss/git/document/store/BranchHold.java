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
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.ReferenceListing;
import de.cuioss.git.document.core.ReferenceListingException;
import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.core.RepositoryOperations.FetchInput;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.core.TreeBound;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * The hold of the branches of one bare clone before a commit outside the paths of its key (GDR-STORE-26; checked
 * against JGit 8.0.0).
 * <p>
 * Every fetch of the store writes the remote branches to the clone-only references {@link StoreReferences#FETCHED_HEADS}
 * ({@link StoreReferences#FETCH_REF_SPECS}); the clone's {@code refs/heads/<branch>}, the reference every reader of
 * the clone reads ({@link StoreIndex}, the {@link CommitListener}s and the components that read
 * {@link StoreWriter#repository()}), is moved by the store only: by this class to the held tip of a fetched
 * branch, and by a save or finalize to the commit it pushed, which it checked before the push ({@link #beforePush})
 * on top of a tip this class passed. A branch the remote
 * deleted is removed by the pruning fetch itself as well: JGit 8.0.0 {@code Transport.fetch} adds, for each requested
 * specification, the first configured one with a destination whose source equals the requested one's, here the
 * {@code remote.origin.fetch} specification {@code +refs/heads/*:refs/heads/*} of the clone, through which
 * {@code FetchProcess} writes no branch, since the requested specification matched every remote branch first, and
 * {@code FetchProcess.deleteStaleTrackingRefs} prunes by it. The hold covers branches: the Git tags, the version tags
 * among them, are fetched into the clone as the remote holds them, unchecked. The allowed signers are read from
 * {@code signing.allowed-signers} on every open and every fetch, never from the repository. Without that key, or with a
 * file in which no entry carries {@code paths}, no commit is judged and only the tree of each fetched tip is checked.
 * <p>
 * The tree of a fetched tip must be usable ({@link BoundedTrees}): within the bound of a tree, with every directory
 * readable. A branch whose tip has another one is held at the newest commit of its first-parent chain with a usable
 * tree, the commit after it being the offending one; it is released with the fetch that brings a tip with a usable
 * tree. So one commit whose tree contains itself many times keeps back its branch, and no reader of the clone meets it.
 * <p>
 * While a key is restricted, every commit of the fetched tip of every branch is judged with the per-commit check of
 * {@link SignatureVerification}, once for the clone and the list: {@link HoldStates} keeps the judgements from one call
 * to the next, whether the branch is held or not, so {@link #open} judges every commit and a later {@link #fetch} or
 * {@link #beforePush} the commits it does not know. They are kept by commit id, so a tip another writer of the clone
 * moved a branch to is judged like a fetched one. When the file lists other keys than at the previous call
 * ({@link AllowedSigners#sameLines}), every commit is judged again.
 * <p>
 * A commit whose check is {@link SignatureVerification.Reason#OUTSIDE_PATHS} is offending, and so is a commit above
 * {@link ExplicitSave#BLOB_LIMIT}, whoever signed it, unless it changes no file: its signature is not verified and every
 * path it changes counts as outside ({@link SignatureVerification#holdCheck}). The walks and reference updates of the
 * hold read such a commit's header only ({@link HeaderOnlyReader}). A commit of a restricted key whose changed paths
 * cannot be listed, since a tree is not usable, is offending too, and only a commit that gives back a whole tree
 * restores it ({@link HoldStates}). Seen from a later commit, an offending commit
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
 * The held tip of a branch is the newest commit of the first-parent chain of its fetched tip with a usable tree and
 * from which no unresolved offending commit is reachable; without one the branch is absent from the clone. The branch
 * moves there by a compare-and-swap expecting the tip read before the check, forced since a hold may move it back; a
 * lost swap reads the tip again and checks again, up to {@value #MOVE_ATTEMPTS} times. A branch whose fetched reference
 * is gone is deleted the same way, and a hold recorded for it released. A branch held before its fetched tip is
 * recorded as a {@link StoreWriter.HeldBranch} with the oldest unresolved offending commit the next commit of the chain
 * reaches, logged once as {@code GIT_STORE-115} with the alias and the two commit ids, and its release as {@code
 * GIT_STORE-11}.
 * <p>
 * The hold runs under the transport lock of the clone, which every fetch, save and finalize takes; {@link #open} runs
 * before the writer is returned. A save or finalize onto a held branch is refused by its caller with the detail
 * {@code <branch>}{@value #HELD_BEFORE}{@code <offending commit id>}. A save or finalize also checks the commit it wrote
 * before pushing it ({@link #beforePush}): a commit whose check is {@link SignatureVerification.Reason#OUTSIDE_PATHS},
 * because the store's own key is listed with {@code paths} that do not cover it, or because it is above
 * {@link ExplicitSave#BLOB_LIMIT} while a key is restricted, is refused with the detail
 * {@code <target branch>}{@value #OUTSIDE_OWN_PATHS} and never pushed, so the store does not publish a commit the hold
 * of every other instance would hold the branch before. For the same reason a commit whose tree is not usable is
 * refused with {@code <target branch>}{@value #TREE_ABOVE_BOUND}, with and without a restricted key. When the allowed
 * signers changed since the last completed hold, the commit's whole history is judged with the new list, and a commit
 * on a history it would hold is refused with {@code <target branch>}{@value #HELD_BEFORE}{@code <offending commit id>}.
 * <p>
 * Expected failures are results. A fault of one branch, an unreadable commit of its history, a reference file of the
 * branch or of its fetched reference that is no reference, a fetch of the branch that failed or a move that was not
 * made, leaves that branch as it is, and the other branches are held; it is recorded ({@link #fault}), and
 * {@link #fetch} then ends as the passed-on {@link GitOutcome#FAILED} naming the first such branch and the class of
 * the exception. A save, a finalize and a due check ask for the branches they use ({@link #fetchFor}) and go on
 * beside the fault of another one; a branch with a fault takes no write. {@link #open} ends as a success beside such
 * faults, after it took every branch with a fault out of the clone, so no reader meets a branch its open did not
 * check. A branch with a fault that the clone does not hold, one taken out or one whose fetch failed before the
 * clone ever held it, is told to the readers of every writer of the clone ({@link RepositoryGuard#takenOut()}), so
 * none takes it for a branch that does not exist; the hold that checks it again marks its move as a return
 * ({@link StoreEvents.Update#returned()}).
 * A failure that names no branch, a directory of references that cannot be listed, a damaged {@code packed-refs} or an
 * allowed-signers file that cannot be read, ends every call and names the alias instead. Every commit, tree and blob the hold reads is read through {@link RepositoryReader}
 * of {@code git-core}, which converts JGit's unchecked parse failures, a tree that ends inside an entry and an object
 * too large to load included, into a {@code CorruptObjectException} with the JGit exception as its cause; the hold
 * keeps no conversion of its own. A tree that cannot be read is no failure: it holds its branch, as one above the
 * bound. A tree too large for the merger of an offending merge is the refusal {@code InCoreMerger} maps in {@code
 * git-core}, so that merge takes its first parent's state. A configured allowed-signers file that cannot be read is the
 * result of {@link AllowedSigners#from}. Every other exception propagates. Nothing this class logs or returns names a
 * key, a principal or a path (GDR-NFR-3); a detail names a reference and a commit id only.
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

    /**
     * The detail, after the target branch, of a save or finalize whose tree is above the bound of a tree
     * ({@link BoundedTrees}) or cannot be read; the commit is not pushed.
     */
    static final String TREE_ABOVE_BOUND = ": tree above " + TreeBound.MAX_ENTRIES + " entries or "
            + TreeBound.MAX_LEVELS + " levels or not readable, not pushed";

    /** The detail of a draft whose tree would be above the bound of a tree ({@link BoundedTrees}); no commit is written. */
    static final String DRAFT_ABOVE_BOUND = "draft: tree above " + TreeBound.MAX_ENTRIES + " entries or "
            + TreeBound.MAX_LEVELS + " levels, not written";

    /** The detail, after the branch, of a branch whose compare-and-swap was lost on every attempt. */
    static final String NOT_MOVED = ": the held tip was not moved";

    /** The detail, after the branch or the alias, of a hold that could not read the clone. */
    static final String HOLD = ": hold: ";

    /** The detail, after the branch, of a branch whose own fetch failed, before the detail of that fetch. */
    static final String FETCH_FAULT = ": fetch: ";

    /** The class a damaged reference file of a branch is named by in the detail of its fault. */
    private static final String DAMAGED = "ReferenceListingException";

    /** The start of a fetch specification whose source is a branch. */
    private static final String BRANCH_SOURCE = "+" + StoreReferences.HEADS;

    /** The fetch specifications of the branches: those of {@link StoreReferences#FETCH_REF_SPECS} by their source. */
    private static final List<String> BRANCH_SPECS = StoreReferences.FETCH_REF_SPECS.stream()
            .filter(spec -> spec.startsWith(BRANCH_SOURCE)).toList();

    /** The other ones of {@link StoreReferences#FETCH_REF_SPECS}, by their source: the Git tags and the notes. */
    private static final List<String> OTHER_SPECS = StoreReferences.FETCH_REF_SPECS.stream()
            .filter(spec -> !spec.startsWith(BRANCH_SOURCE)).toList();

    /** The attempts of the compare-and-swap of one branch. */
    static final int MOVE_ATTEMPTS = 3;

    private final ExplicitSave.Clone clone;
    private final RepositoryOperations operations;
    private final TechnicalUser user;
    private final StoreConfiguration configuration;
    private final BoundedTrees trees;
    private final Map<String, StoreWriter.HeldBranch> holds = new ConcurrentHashMap<>();

    /**
     * The branches the last hold could not check, each with the detail of its fault; replaced by every hold that
     * visited every branch. Written under the transport lock of the clone only.
     */
    private final Map<String, String> faults = new ConcurrentHashMap<>();

    /**
     * Whether the last open or fetch visited every branch, so that {@link #faults} names every branch that was not
     * checked; {@code false} after one that ended before, as a fetch the remote did not answer. Read and written under
     * the transport lock of the clone only.
     */
    private boolean confined;

    /**
     * The allowed signers the last hold checked with, when it completed; {@code null} before the first one, after one
     * that failed, without a configured file, and after a check before a push ({@link #beforePush}) that read another
     * list, since the pushed commit was not judged with this one. Read and written under the transport lock of the clone
     * only.
     */
    private @Nullable AllowedSigners checkedWith;

    /**
     * The commits judged with the restricted list last read; {@code null} before the first judgement and while no key is
     * restricted. Kept from one call to the next, so a call judges the commits new to it only ({@link #judge}); it
     * needs no reset after a hold that failed, since a state depends on the commit and the list alone. Read and written
     * under the transport lock of the clone only.
     */
    private @Nullable HoldStates states;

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
        this.trees = new BoundedTrees(clone.repository());
    }

    /**
     * Holds every branch of a clone just opened, before its writer is returned: a branch without a fetched reference,
     * the branches of a clone the remote was just cloned into or of a clone written before the fetched references,
     * first gets one at its tip, and a fetched reference behind its branch, which an accepted push left unwritten, is
     * moved to the tip ({@link #fetchedRecorded}); then every fetched tip is checked. A branch for which that fails is
     * recorded ({@link #fault}), and the others are held; the open then succeeds, after it took every branch with a
     * fault out of the clone ({@link #takenOut}): what an earlier process checked is no check of this one, whose
     * list of keys may differ, so no reader of the writer meets a branch this hold did not check. A branch whose
     * move was lost ends the open, since it may stand beyond the commit it is held before. Every move of a branch of
     * the clone is added to {@code updates}, which the opening hands to the other writers of the clone, whose observers read the
     * branches this hold moved.
     *
     * @param updates the updates of the open
     * @return {@link StoreOutcome#OK}, also beside the faults of branches; the result of {@link AllowedSigners#from}
     *         for a configured file that cannot be read; or the passed-on {@link GitOutcome#FAILED} with
     *         {@code <alias>: hold: <class name>} for a clone whose branches cannot be listed, with
     *         {@code <branch>}{@value #NOT_MOVED}, or with the detail of the fault of a branch that could not be
     *         taken out
     */
    StoreResult<Boolean> open(List<StoreEvents.Update> updates) {
        confined = false;
        SortedMap<String, String> failures = new TreeMap<>();
        try {
            for (Ref branch : RepositoryReader.listing(clone.repository(), StoreReferences.HEADS).references()) {
                recordFetched(branch).ifPresent(detail -> failures.put(branch.getName(), detail));
            }
        }
        // the branches of an unreadable clone cannot be listed
        catch (IOException e) {
            return failed(clone.alias(), e.getClass());
        }
        StoreResult<Boolean> held = holdAll(updates, failures, false);
        if (held.isOk() || !confined) {
            return held;
        }
        // a branch that was not moved may stand beyond the commit it is held before: no writer is opened over it
        Optional<String> notMoved = faults.values().stream().filter(detail -> detail.endsWith(NOT_MOVED)).sorted()
                .findFirst();
        if (notMoved.isPresent()) {
            confined = false;
            return new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null, notMoved.get());
        }
        for (String branch : new TreeSet<>(faults.keySet())) {
            Optional<StoreResult<Boolean>> ended = takeOut(branch, held, updates);
            if (ended.isPresent()) {
                confined = false;
                return ended.get();
            }
        }
        return StoreResult.ok(Boolean.TRUE);
    }

    /**
     * Opens a clone that was created without a fetch, since the fetch of every reference failed: the open of
     * {@link #open}, then the fetch of {@link #fetch}, which goes branch by branch after it failed as a whole. Such a
     * clone holds no branch before, so every branch it gets was checked.
     *
     * @param updates the updates of the open
     * @return the result of {@link #open} when that fails; {@link StoreOutcome#OK} when the fetch succeeded or ended
     *         at branches alone; the result of {@link #fetch} otherwise
     */
    StoreResult<Boolean> openFetching(List<StoreEvents.Update> updates) {
        StoreResult<Boolean> opened = open(updates);
        if (!opened.isOk()) {
            return opened;
        }
        StoreResult<Boolean> fetched = fetch(updates);
        return fetched.isOk() || confined ? StoreResult.ok(Boolean.TRUE) : fetched;
    }

    /**
     * Takes one branch with a fault out of the clone at an open and tells it to the readers of every writer of the
     * clone before the branch goes ({@link RepositoryGuard#takeOut}): it is not there, and not because it is empty.
     * A branch that stays is told to none, unless an earlier hold told it.
     *
     * @param held what the open answers when the branch is not at the tip read
     * @return the result that ends the open, or empty when the branch is out: a branch that was not checked and
     *         cannot be taken out would be read unchecked
     */
    private Optional<StoreResult<Boolean>> takeOut(String branch, StoreResult<Boolean> held,
            List<StoreEvents.Update> updates) {
        // what an earlier hold told stays told when this one cannot take the branch out
        boolean added = clone.guard().takeOut(branch);
        try {
            if (takenOut(branch, updates)) {
                if (added) {
                    clone.guard().countTakenOut(branch);
                }
                return Optional.empty();
            }
        } catch (IOException e) {
            keep(branch, added);
            return Optional.of(failed(clone.alias(), e.getClass()));
        }
        keep(branch, added);
        return Optional.of(held);
    }

    /** Withdraws the mark of a branch that stays, when this hold set it. */
    private void keep(String branch, boolean added) {
        if (added) {
            clone.guard().keep(branch);
        }
    }

    /**
     * Takes a branch the hold of an open could not check out of the clone, by a forced compare-and-delete expecting
     * its tip. Its fetched reference stays where it is, so the next hold that can check the branch brings it back. A
     * branch whose own reference file is no reference stays: the checked lookup answers it to no reader.
     *
     * @return whether no reader is answered the branch; {@code false} when it was not at the tip read
     */
    private boolean takenOut(String branch, List<StoreEvents.Update> updates) throws IOException {
        @Nullable ObjectId current;
        try {
            current = tip(clone.repository(), branch);
        } catch (ReferenceListingException _) {
            return true;
        }
        if (current == null) {
            return true;
        }
        if (!move(branch, current, null)) {
            return false;
        }
        updates.add(new StoreEvents.Update(branch, current.name(), null));
        return true;
    }

    /** The branches an earlier hold of the clone told as lacking and that failed again now. */
    private Set<String> stillOut(Set<String> failed) {
        Set<String> kept = new TreeSet<>(clone.guard().takenOut());
        kept.retainAll(failed);
        return kept;
    }

    /** The branches an earlier hold of the clone told as lacking and that are neither held nor failed now. */
    private Set<String> toldBefore(Set<String> held, Set<String> failed) {
        Set<String> kept = new TreeSet<>();
        for (String told : clone.guard().takenOut()) {
            if (!held.contains(told) && !failed.contains(told)) {
                kept.add(told);
            }
        }
        return kept;
    }

    /**
     * The branches among those with a fault that the clone does not answer: a reader would take each for a branch
     * that does not exist, while the remote may hold it. One whose reference cannot be read counts, since the checked
     * lookup answers it to no reader.
     */
    private Set<String> lacking(Set<String> faulty) {
        Set<String> lacking = new TreeSet<>();
        for (String branch : faulty) {
            try {
                if (tip(clone.repository(), branch) == null) {
                    lacking.add(branch);
                }
            } catch (IOException _) {
                lacking.add(branch);
            }
        }
        return lacking;
    }

    /**
     * Marks the return of a branch the clone lacked unchecked and that the hold has now checked: the move of the
     * branch among the updates added since {@code from} is marked as returned, and a branch that stands where it
     * stood, as after the repair of its own reference file, gets an update of its own, so the indexes and the
     * listeners of every writer read it again ({@link StoreEvents.Update#returned()}). A branch the remote deleted
     * meanwhile returns nothing.
     *
     * @throws IOException if the tip of a branch that stands where it stood cannot be read
     */
    private void returned(String branch, List<StoreEvents.Update> updates, int from) throws IOException {
        for (int index = updates.size() - 1; index >= from; index--) {
            StoreEvents.Update update = updates.get(index);
            if (update.ref().equals(branch)) {
                updates.set(index, new StoreEvents.Update(branch, update.oldId(), update.newId(), true));
                return;
            }
        }
        @Nullable ObjectId tip = tip(clone.repository(), branch);
        if (tip != null) {
            updates.add(new StoreEvents.Update(branch, tip.name(), tip.name(), true));
        }
    }

    /**
     * Records the tip of one branch of a clone being opened ({@link #fetchedRecorded}).
     *
     * @return the detail of the failure, or empty when the fetched reference is as the hold needs it
     */
    private Optional<String> recordFetched(Ref branch) {
        String name = branch.getName();
        @Nullable ObjectId tip = branch.getObjectId();
        if (tip == null) {
            return Optional.empty();
        }
        String fetched = StoreReferences.FETCHED_HEADS + name.substring(StoreReferences.HEADS.length());
        try {
            return fetchedRecorded(fetched, tip) ? Optional.empty() : Optional.of(name + NOT_MOVED);
        }
        // a malformed or too large commit of the branch (RepositoryReader), or a fetched reference file that is none
        catch (IOException e) {
            return Optional.of(name + HOLD + e.getClass().getSimpleName());
        }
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
        @Nullable ObjectId recordedTip = tip(repository, fetched);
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
        try (var headers = new HeaderOnlyReader(clone.repository()); RevWalk walk = RepositoryReader.walk(headers)) {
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
     * references are not. A checkpoint tag or a notes reference of the anchoring the fetch removed or set back is
     * logged ({@link FetchedAnchoring}). A configured allowed-signers file that cannot be read ends the fetch after it ran, with no
     * branch moved by the hold; a branch the remote deleted is already pruned by then.
     *
     * @param updates the updates of the operation
     * @return {@link StoreOutcome#OK}; the passed-on outcome of the fetch; the result of {@link AllowedSigners#from};
     *         or the passed-on {@link GitOutcome#FAILED} of {@link #open}
     */
    StoreResult<Boolean> fetch(List<StoreEvents.Update> updates) {
        confined = false;
        try {
            // a fetch of every branch would write a fetched reference whose file is no reference anew, and the
            // branch would then be written again without a person having looked at the file: branch by branch,
            // which leaves that one out
            if (!RepositoryReader.listing(clone.repository(), StoreReferences.FETCHED_HEADS).damaged().isEmpty()) {
                return fetchBranchByBranch(updates, null);
            }
        }
        // the fetched references of an unreadable clone cannot be listed
        catch (IOException e) {
            return failed(clone.alias(), e.getClass());
        }
        Map<String, String> anchoring = FetchedAnchoring.standing(clone.repository());
        var fetched = operations.fetch(fetchOf(StoreReferences.FETCH_REF_SPECS, true));
        if (fetched.isOk()) {
            StoreEvents.fetched(fetched.value(), updates);
            FetchedAnchoring.report(clone.repository(), clone.alias(), fetched.value());
            return holdAll(updates, new TreeMap<>(), true);
        }
        // the fetch answers no updates: what it moved before it failed is read from the clone
        FetchedAnchoring.reportMoved(clone.repository(), clone.alias(), anchoring);
        if (fetched.outcome() != GitOutcome.FAILED) {
            return StoreResult.passOn(fetched);
        }
        return fetchBranchByBranch(updates, fetched);
    }

    /**
     * Fetches branch by branch, after the fetch of every reference failed or in its place while a fetched reference
     * file is no reference, so that the fault of one branch stays with it: the
     * Git tags and the notes in one fetch, then every branch the remote advertises whose fetched reference does not
     * stand at the advertised commit in a fetch of its own, and the fetched references of the branches the remote no
     * longer advertises are deleted, as the pruning fetch deletes them. A branch whose own fetch fails keeps its
     * fetched reference and its branch of the clone where they were and is passed to the hold as failed; the other
     * branches are held. JGit 8.0.0 {@code FetchProcess.executeImp} parses the fetched tips when it updates the
     * tracking references, after the objects arrived, so one commit it cannot parse ends the fetch of every branch
     * asked for with it and of none asked for alone.
     * <p>
     * The cost is one listing of the remote, one fetch of the other references and one fetch for every branch that
     * moved or failed, on every fetch while a branch fails.
     *
     * @param updates the updates of the operation
     * @param whole   the failed fetch of every reference; {@code null} when none was made
     * @return the result of {@link #holdAll}; the failure of the first fetch when the remote cannot be listed; or the
     *         passed-on outcome of a fetch here that failed for the whole remote
     */
    private StoreResult<Boolean> fetchBranchByBranch(List<StoreEvents.Update> updates,
            @Nullable GitResult<?> whole) {
        var advertised = operations.advertised(fetchOf(BRANCH_SPECS, false));
        if (!advertised.isOk()) {
            return StoreResult.passOn(whole == null ? advertised : whole);
        }
        Map<String, String> anchoring = FetchedAnchoring.standing(clone.repository());
        var others = operations.fetch(fetchOf(OTHER_SPECS, true));
        if (!others.isOk()) {
            FetchedAnchoring.reportMoved(clone.repository(), clone.alias(), anchoring);
            return StoreResult.passOn(others);
        }
        StoreEvents.fetched(others.value(), updates);
        FetchedAnchoring.report(clone.repository(), clone.alias(), others.value());
        SortedMap<String, String> failures = new TreeMap<>();
        Map<String, String> branches = Objects.requireNonNull(advertised.value());
        try {
            for (Map.Entry<String, String> branch : branches.entrySet()) {
                Optional<StoreResult<Boolean>> ended = fetchOne(branch.getKey(), branch.getValue(), failures);
                if (ended.isPresent()) {
                    return ended.get();
                }
            }
            pruneFetched(branches.keySet(), failures);
        }
        // the fetched references of an unreadable clone cannot be listed
        catch (IOException e) {
            return failed(clone.alias(), e.getClass());
        }
        return holdAll(updates, failures, true);
    }

    /**
     * Fetches one branch into its fetched reference, unless that already stands at the advertised commit.
     *
     * @param failures receives the branch with the detail of a fetch that failed for it
     * @return the passed-on outcome of a fetch that failed for the whole remote, which ends the call; else empty
     */
    private Optional<StoreResult<Boolean>> fetchOne(String branch, String advertised,
            SortedMap<String, String> failures) {
        String fetchedRef = StoreReferences.FETCHED_HEADS + branch.substring(StoreReferences.HEADS.length());
        try {
            @Nullable ObjectId fetched = tip(clone.repository(), fetchedRef);
            if (fetched != null && fetched.name().equals(advertised)) {
                return Optional.empty();
            }
        } catch (IOException e) {
            failures.put(branch, branch + HOLD + e.getClass().getSimpleName());
            return Optional.empty();
        }
        var one = operations.fetch(fetchOf(List.of("+" + branch + ":" + fetchedRef), false));
        if (one.isOk()) {
            return Optional.empty();
        }
        if (one.outcome() != GitOutcome.FAILED) {
            return Optional.of(StoreResult.passOn(one));
        }
        failures.put(branch, branch + FETCH_FAULT + one.detail());
        return Optional.empty();
    }

    /**
     * Deletes the fetched reference of every branch the remote no longer advertises, as the pruning fetch of every
     * reference does; the hold then deletes the branch of the clone. A fetched reference whose file is no reference,
     * also one above a packed entry, is left to the hold, which records its branch as failed. A deletion that is lost,
     * as at a lock another process holds, is the fault of that branch: the hold does not move the branch of the clone
     * to a fetched tip the remote dropped.
     *
     * @param failures receives the branch with the detail of a deletion that was lost
     */
    private void pruneFetched(Set<String> advertised, SortedMap<String, String> failures) throws IOException {
        Repository repository = clone.repository();
        ReferenceListing listing = RepositoryReader.listing(repository, StoreReferences.FETCHED_HEADS);
        for (Ref fetched : listing.references()) {
            String branch = StoreReferences.HEADS + fetched.getName().substring(StoreReferences.FETCHED_HEADS.length());
            if (!advertised.contains(branch) && !listing.damaged().contains(fetched.getName())) {
                RefUpdate update = repository.updateRef(fetched.getName());
                update.setForceUpdate(true);
                update.disableRefLog();
                RefUpdate.Result result = update(update, true);
                if (result == RefUpdate.Result.IO_FAILURE || result == RefUpdate.Result.LOCK_FAILURE
                        || result == RefUpdate.Result.REJECTED) {
                    // the fetched reference stays at a tip the remote dropped: its branch is not held from it
                    failures.put(branch, branch + FETCH_FAULT + result);
                }
            }
        }
    }

    private FetchInput fetchOf(List<String> refSpecs, boolean prune) {
        return FetchInput.builder().root(clone.gitDir()).remote(StoreReferences.ORIGIN).refSpecs(refSpecs)
                .credentials(user.credentials()).prune(prune).build();
    }

    /**
     * Fetches as {@link #fetch} does, for a caller that uses the named branches only: a fetch that ended at the
     * faults of other branches is a success for it, since every other branch was fetched and held, and one that ended
     * at a fault of a named branch is the passed-on {@link GitOutcome#FAILED} with the detail of that fault.
     *
     * @param updates  the updates of the operation
     * @param branches the full names of the branches the caller reads or writes
     * @return {@link StoreOutcome#OK}; the failure of the first named branch with a fault; or the result of
     *         {@link #fetch} that names no branch
     */
    StoreResult<Boolean> fetchFor(List<StoreEvents.Update> updates, String... branches) {
        StoreResult<Boolean> fetched = fetch(updates);
        if (fetched.isOk() || !confined) {
            return fetched;
        }
        for (String branch : branches) {
            @Nullable String fault = faults.get(branch);
            if (fault != null) {
                return new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null, fault);
            }
        }
        return StoreResult.ok(Boolean.TRUE);
    }

    /**
     * Fetches as {@link #fetchFor(List, String...)} does, for a caller that names the branches it uses by a
     * condition, as every branch of one collection, those the clone lacks included.
     *
     * @param updates the updates of the operation
     * @param uses    whether the caller reads or writes a branch, by its full name
     * @return {@link StoreOutcome#OK}; the failure of the first branch with a fault the caller uses, by name; or the
     *         result of {@link #fetch} that names no branch
     */
    StoreResult<Boolean> fetchFor(List<StoreEvents.Update> updates, Predicate<String> uses) {
        StoreResult<Boolean> fetched = fetch(updates);
        if (fetched.isOk() || !confined) {
            return fetched;
        }
        for (Map.Entry<String, String> fault : new TreeMap<>(faults).entrySet()) {
            if (uses.test(fault.getKey())) {
                return new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null, fault.getValue());
            }
        }
        return StoreResult.ok(Boolean.TRUE);
    }

    /**
     * Returns the fault of a branch the last hold could not check.
     *
     * @param branch the full name of the branch
     * @return the detail of the fault, or empty when the branch was checked
     */
    Optional<String> fault(String branch) {
        return Optional.ofNullable(faults.get(branch));
    }

    /**
     * Tells whether the last open or fetch ended at the faults of branches alone: every other branch was fetched and
     * held.
     *
     * @return whether the last call failed for branches only
     */
    boolean endedAtBranches() {
        return confined;
    }

    /**
     * Tells whether the last hold left a branch unchecked.
     *
     * @return whether a branch has a fault
     */
    boolean anyFault() {
        return !faults.isEmpty();
    }

    /**
     * Returns every branch the last hold could not check, sorted by branch.
     *
     * @return the faults
     */
    List<StoreWriter.BranchFault> branchFaults() {
        return faults.entrySet().stream().map(fault -> new StoreWriter.BranchFault(fault.getKey(), fault.getValue()))
                .sorted(Comparator.comparing(StoreWriter.BranchFault::branch)).toList();
    }

    /**
     * Records a commit the remote accepted onto a branch as its fetched tip, as the next fetch would write it, so a
     * later hold does not take the branch back to an older fetched tip; called under the transport lock after an
     * accepted push of a save or finalize, whose commit was judged before the push ({@link #beforePush}).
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
        RefUpdate.Result result = RepositoryReader.update(clone.repository(), update);
        if (result == RefUpdate.Result.IO_FAILURE || result == RefUpdate.Result.LOCK_FAILURE
                || result == RefUpdate.Result.REJECTED) {
            throw new IOException("the fetched reference of a branch was not written: " + result);
        }
    }

    /**
     * Checks a commit a save or finalize wrote before it is pushed, so the store never publishes a commit its own hold
     * would hold a branch before, with the allowed signers read from {@code signing.allowed-signers}; called under the
     * transport lock. The commit itself takes the per-commit check of the hold ({@link SignatureVerification#holdCheck}).
     * When the list differs from the one the last completed hold checked with, the history the commit was built on is
     * judged with the list as it is now, and a commit that history would be held before is refused too. The judgements
     * stay for the next call, so a further save under the changed list checks its own commit only. The tree of the
     * commit is checked with and without that key; without it, or with a file in which no entry carries {@code paths},
     * nothing else is refused.
     *
     * @param branch the full name of the branch the commit is pushed onto, for the detail
     * @param commit the written commit
     * @return {@link StoreOutcome#OK} with the detail of the refusal: {@code <branch>}{@value #TREE_ABOVE_BOUND} for a
     *         commit whose tree is not usable, {@code <branch>}{@value #OUTSIDE_OWN_PATHS} for a
     *         commit whose check is {@link SignatureVerification.Reason#OUTSIDE_PATHS},
     *         {@code <branch>}{@value #HELD_BEFORE}{@code <offending commit id>} for a history held under a changed
     *         list, empty for a commit that may be pushed; the result of {@link AllowedSigners#from} for a configured
     *         file that cannot be read; or the passed-on {@link GitOutcome#FAILED} with
     *         {@code <alias>: hold: <class name>} for a commit that cannot be read
     */
    StoreResult<Optional<String>> beforePush(String branch, ObjectId commit) {
        try {
            if (trees.newestUsable(commit).next() != null) {
                return StoreResult.ok(Optional.of(branch + TREE_ABOVE_BOUND));
            }
        } catch (IOException e) {
            return failed(clone.alias(), e.getClass());
        }
        if (configuration.signing().allowedSigners() == null) {
            return StoreResult.ok(Optional.empty());
        }
        var read = AllowedSigners.from(configuration);
        if (!read.isOk()) {
            return new StoreResult<>(read.outcome(), null, read.detail());
        }
        AllowedSigners allowed = Objects.requireNonNull(read.value());
        // no hold judged the branches with this list yet
        boolean changed = !allowed.sameLines(checkedWith);
        if (changed) {
            checkedWith = null;
        }
        if (!allowed.restricted()) {
            states = null;
            return StoreResult.ok(Optional.empty());
        }
        try {
            HoldStates judged = statesFor(allowed);
            Optional<HoldStates.Held> held = judged.judge(commit);
            if (judged.offending(commit)) {
                return StoreResult.ok(Optional.of(branch + OUTSIDE_OWN_PATHS));
            }
            // under the list of the last hold, a branch held before this commit was refused before the commit was written
            return StoreResult.ok(held.filter(hold -> changed)
                    .map(hold -> branch + HELD_BEFORE + hold.offending().name()));
        }
        // an unreadable clone and a malformed or too large commit (RepositoryReader) end the check as a result
        catch (IOException e) {
            return failed(clone.alias(), e.getClass());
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

    /**
     * Holds every branch, each for itself: one that fails is left as it is and the next one held.
     *
     * @param updates  the updates of the operation
     * @param failures the details of the branches that failed before the hold, by branch, which are left as they are;
     *                 those that fail here are added
     * @param afterFetch whether a fetch came before the hold, so every branch of the remote was fetched or failed; an
     *                 open without one keeps the branches an earlier hold of the clone told as lacking and that it
     *                 does not visit, as one whose first fetch failed and of which the clone holds no reference
     * @return {@link StoreOutcome#OK}, or the failure of the first branch by name
     */
    private StoreResult<Boolean> holdAll(List<StoreEvents.Update> updates, SortedMap<String, String> failures,
            boolean afterFetch) {
        @Nullable AllowedSigners allowed = null;
        if (configuration.signing().allowedSigners() != null) {
            var read = AllowedSigners.from(configuration);
            if (!read.isOk()) {
                return new StoreResult<>(read.outcome(), null, read.detail());
            }
            allowed = Objects.requireNonNull(read.value());
        }
        if (trees.nextPass()) {
            states = null;
        }
        @Nullable HoldStates judged = allowed != null && allowed.restricted() ? statesFor(allowed) : null;
        states = judged;
        // unset until every branch is held: a hold that fails part way leaves branches as an earlier list held them
        checkedWith = null;
        Repository repository = clone.repository();
        try {
            // a held branch the remote deleted may have no reference left, so the holds are visited as well
            Set<String> branches = new TreeSet<>(holds.keySet());
            ReferenceListing heads = RepositoryReader.listing(repository, StoreReferences.HEADS);
            ReferenceListing fetchedHeads = RepositoryReader.listing(repository, StoreReferences.FETCHED_HEADS);
            for (Ref branch : heads.references()) {
                branches.add(branch.getName());
            }
            for (Ref fetched : fetchedHeads.references()) {
                branches.add(branchOf(fetched.getName()));
            }
            // a reference file that is no reference is a fault of its branch, which is left as it is
            for (String damaged : heads.damaged()) {
                failures.putIfAbsent(damaged, damaged + HOLD + DAMAGED);
            }
            for (String damaged : fetchedHeads.damaged()) {
                failures.putIfAbsent(branchOf(damaged), branchOf(damaged) + HOLD + DAMAGED);
            }
            branches.removeAll(failures.keySet());
            for (String branch : branches) {
                holdListed(branch, judged, updates, failures);
            }
            // every branch was visited: what the clone lacks unchecked is what failed here and is not there
            Set<String> lacking = lacking(failures.keySet());
            // a branch of the list that failed again stays in it, also one the clone answers again because its
            // return could not be told: the hold that checks it tells the return
            lacking.addAll(stillOut(failures.keySet()));
            if (!afterFetch) {
                // and what an earlier hold told and this one, without a fetch, could not visit
                lacking.addAll(toldBefore(branches, failures.keySet()));
            }
            clone.guard().takenOut(lacking);
        }
        // the branches of an unreadable clone cannot be listed; every other exception propagates
        catch (IOException e) {
            return failed(clone.alias(), e.getClass());
        }
        boolean known = faults.keySet().equals(failures.keySet());
        faults.keySet().retainAll(failures.keySet());
        faults.putAll(failures);
        confined = true;
        if (failures.isEmpty()) {
            checkedWith = allowed;
            return StoreResult.ok(Boolean.TRUE);
        }
        if (!known) {
            LOGGER.warn(GitStoreLogMessages.WARN.BRANCHES_NOT_CHECKED, failures.size(), clone.alias());
        }
        return new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                failures.firstEntry().getValue());
    }

    /**
     * Holds one listed branch and records its fault, or, for a branch an open took out of the clone that could be
     * checked again, its return ({@link #returned}).
     */
    private void holdListed(String branch, @Nullable HoldStates judged, List<StoreEvents.Update> updates,
            SortedMap<String, String> failures) {
        boolean out = clone.guard().takenOut(branch);
        int from = updates.size();
        Optional<String> failure = holdOrFail(branch, judged, updates);
        if (failure.isPresent()) {
            failures.put(branch, failure.get());
        } else if (out) {
            try {
                returned(branch, updates, from);
            } catch (IOException e) {
                // not told as returned: it stays a branch with a fault, and the next hold tells its return
                failures.put(branch, branch + HOLD + e.getClass().getSimpleName());
            }
        }
    }

    /**
     * Holds one branch and answers a branch that cannot be read, such as one with a malformed or too large commit,
     * which every read of the hold converts into a {@code CorruptObjectException} through {@link RepositoryReader}, as
     * the detail of a failure, so the next branch is held all the same.
     */
    private Optional<String> holdOrFail(String branch, @Nullable HoldStates judged, List<StoreEvents.Update> updates) {
        try {
            return hold(branch, judged, updates);
        } catch (IOException e) {
            return Optional.of(branch + HOLD + e.getClass().getSimpleName());
        }
    }

    /**
     * Holds one branch: checks, then moves it by compare-and-swap, checking again after a lost swap.
     *
     * @return empty when the branch was moved or stays; the detail of the failure otherwise
     */
    private Optional<String> hold(String branch, @Nullable HoldStates judged, List<StoreEvents.Update> updates)
            throws IOException {
        Repository repository = clone.repository();
        String fetchedRef = StoreReferences.FETCHED_HEADS + branch.substring(StoreReferences.HEADS.length());
        for (int attempt = 1; attempt <= MOVE_ATTEMPTS; attempt++) {
            @Nullable ObjectId current = tip(repository, branch);
            @Nullable ObjectId fetched = tip(repository, fetchedRef);
            Decision decision = decision(fetched, judged);
            if (settle(branch, current, decision, updates)) {
                return Optional.empty();
            }
            LOGGER.debug("A branch of %s moved during its hold, attempt %s of %s", clone.alias(), attempt,
                    MOVE_ATTEMPTS);
        }
        return Optional.of(branch + NOT_MOVED);
    }

    /**
     * The judgements for a list: those kept, when they were made with the same keys, else none yet, since a changed
     * file may make an earlier commit offending or restoring.
     */
    private HoldStates statesFor(AllowedSigners allowed) {
        @Nullable HoldStates kept = states;
        if (kept == null || !kept.judgedWith(allowed)) {
            kept = new HoldStates(clone.repository(), allowed, trees);
            states = kept;
        }
        return kept;
    }

    /**
     * Decides the held tip of one branch from its fetched tip: back to the newest commit with a usable tree, then to
     * the newest one no unresolved offending commit is reachable from, until a commit is both.
     *
     * @param fetched the fetched tip; {@code null} when the remote deleted the branch
     * @param judged  the judged commits; {@code null} to check the trees only
     * @return the held tip and the offending commit before it, or the fetched tip without one
     */
    private Decision decision(@Nullable ObjectId fetched, @Nullable HoldStates judged) throws IOException {
        @Nullable ObjectId tip = fetched;
        @Nullable ObjectId offending = null;
        while (tip != null) {
            BoundedTrees.Usable usable = trees.newestUsable(tip);
            @Nullable ObjectId next = usable.next();
            if (next != null) {
                tip = usable.commit();
                offending = next;
            }
            Optional<HoldStates.Held> held = tip == null || judged == null ? Optional.empty() : judged.judge(tip);
            if (held.isEmpty()) {
                return new Decision(tip, offending);
            }
            tip = held.get().tip();
            offending = held.get().offending();
        }
        return new Decision(null, offending);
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
     * Moves a branch by compare-and-swap, without a reflog: to the target, or deletes it for {@code null}. The update
     * detaches, as those of {@code ReferenceUpdater} do: JGit 8.0.0 {@code RefDirectory.newUpdate} resolves a
     * symbolic reference to the reference it points at unless {@code detach} is set (lines 628-644), so a branch of
     * the clone that is a symbolic reference is moved or deleted itself, never the branch it names.
     *
     * @return whether the swap succeeded; {@code false} when the branch was not at {@code expected}
     */
    private boolean move(String branch, @Nullable ObjectId expected, @Nullable ObjectId target) throws IOException {
        RefUpdate update = clone.repository().updateRef(branch, true);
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
     * Updates or deletes a reference of the hold. JGit 8.0.0 {@code RefUpdate.updateImpl} parses the commit the
     * reference stands on and the new one, so both are read as the walks of the hold read them, through the one reader
     * ({@link RepositoryReader#update(ObjectReader, RefUpdate)}): a malformed commit ends an update of
     * the hold as the {@code CorruptObjectException} of every other read, and a forced deletion deletes the
     * reference whatever commit it stands on.
     */
    private RefUpdate.Result update(RefUpdate update, boolean delete) throws IOException {
        try (var headers = new HeaderOnlyReader(clone.repository())) {
            return delete ? RepositoryReader.delete(headers, update) : RepositoryReader.update(headers, update);
        }
    }

    /** The commit a reference of the clone stands at, by the checked lookup: a file that is no reference ends it. */
    private static @Nullable ObjectId tip(Repository repository, String ref) throws IOException {
        return RepositoryReader.reference(repository, ref).map(Ref::getObjectId).orElse(null);
    }

    private static String branchOf(String fetched) {
        return StoreReferences.HEADS + fetched.substring(StoreReferences.FETCHED_HEADS.length());
    }

    private static <V> StoreResult<V> failed(String alias, Class<?> exception) {
        String type = exception.getSimpleName();
        LOGGER.debug("The hold of the branches of %s could not read the clone: %s", alias, type);
        return new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null, alias + HOLD + type);
    }

    /**
     * The decision on a branch.
     *
     * @param tip       the commit the branch points at; {@code null} for an absent branch
     * @param offending the offending commit after it: the oldest unresolved one, or the next one of the chain when its
     *                  tree is not usable; {@code null} when the branch is not held
     */
    private record Decision(@Nullable ObjectId tip, @Nullable ObjectId offending) {
    }
}
