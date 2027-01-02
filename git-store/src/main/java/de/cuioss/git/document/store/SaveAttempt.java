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
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;


import de.cuioss.git.document.core.GitCommitMetadata;
import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.InCoreWriter;
import de.cuioss.git.document.core.ReferenceUpdater;
import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.core.RepositoryOperations.PushInput;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.core.RepositoryReader.PathChange;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * One attempt of an explicit save ({@link ExplicitSave}), run under the clone's transport lock: the fetch through the
 * {@link BranchHold}, the base, the changes and conflicts read by {@link SaveTrees}, the per-attempt {@link SaveStep},
 * the signed commit, the leased push and, once the remote accepted it, the move of the local branch and the settling
 * of the draft. {@link ExplicitSave} documents the behaviour; this class holds the steps of one attempt, so the save
 * itself keeps the requests, the locks, the loop over the attempts and the emission.
 * <p>
 * A detail names the target branch or a field, never a path, a content, a draft reference or an address (GDR-NFR-3).
 * The branch of a per-key collection carries its readable key, which may be a pseudonym ({@link ExplicitSave}).
 */
final class SaveAttempt {

    /** The log category of the save, shared with {@link ExplicitSave}, so the records of a save keep one logger. */
    private static final CuiLogger LOGGER = new CuiLogger(ExplicitSave.class);

    /** The detail of a draft without changes in a repository without its target branch. */
    static final String NOTHING_TO_SAVE = "draft: no changes and no target branch";

    /** The detail of a save from the step alone in a repository without its target branch. */
    static final String NO_TARGET_BRANCH = "step: no target branch";

    /** The detail of a save whose per-attempt step refused, after the target. */
    static final String STEP_REFUSED = ": step: refused";

    /** The detail of a save whose per-attempt step threw, after the target and before the class of the exception. */
    static final String STEP_FAILED = ": step: ";

    /**
     * The detail, after the target, of a save that could not record the draft commit it applies, or bring that record
     * up to date.
     */
    static final String NOT_RECORDED = ": the applied draft was not recorded";

    /** The detail of a save whose step moves a path that an edit, a binary or another move names as well. */
    static final String MOVE_TWICE = "moves: a path is named twice";

    /** The detail of a save whose step moves a path the produced tree of the attempt holds no file at. */
    static final String MOVE_NO_FILE = "moves: no file to move";

    private final ExplicitSave.Clone clone;
    private final RepositoryOperations operations;
    private final TechnicalUser user;
    private final ExplicitSave.Committing committing;
    private final int attempts;
    private final BranchHold hold;
    private final InCoreWriter writer = new InCoreWriter();
    private final ReferenceUpdater updater = new ReferenceUpdater(writer);

    /**
     * Creates the attempts of the saves of a clone.
     *
     * @param clone      the bare clone
     * @param operations the repository operations of {@code git-core}, for the push
     * @param user       the technical user, holder of the credentials of every push
     * @param committing the identities, the signing seam and the clock of the save commits
     * @param attempts   the attempts of a save ({@code save.max-attempts}), at least 1; also the attempts of the
     *                   compare-and-delete that settles a draft
     * @param hold       the hold of the branches of the clone, through which every attempt fetches (GDR-STORE-26)
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if {@code attempts} is less than 1
     */
    SaveAttempt(ExplicitSave.Clone clone, RepositoryOperations operations, TechnicalUser user,
            ExplicitSave.Committing committing, int attempts, BranchHold hold) {
        this.clone = Objects.requireNonNull(clone, "clone");
        this.operations = Objects.requireNonNull(operations, "operations");
        this.user = Objects.requireNonNull(user, "user");
        this.committing = Objects.requireNonNull(committing, "committing");
        if (attempts < 1) {
            throw new IllegalArgumentException("attempts must be at least 1, was " + attempts);
        }
        this.attempts = attempts;
        this.hold = Objects.requireNonNull(hold, "hold");
    }

    /**
     * The attempts of a save.
     *
     * @return the configured attempts, at least 1
     */
    int attempts() {
        return attempts;
    }

    /**
     * The draft a save works on with its signing, read once at the start of the save.
     *
     * @param draft  the draft commit every attempt applies
     * @param target the target branch, named by a failure of the signing
     * @return the draft and a signing prepared by the first attempt that writes a commit
     */
    Drafted drafted(ObjectId draft, String target) {
        return new Drafted(draft, committing.signatures().lazy(target));
    }

    /**
     * The signing of a save from the step alone ({@link #runStep}), which works on no draft.
     *
     * @param target the target branch, named by a failure of the signing
     * @return no draft and a signing prepared by the first attempt that writes a commit
     */
    Drafted undrafted(String target) {
        return new Drafted(null, committing.signatures().lazy(target));
    }

    /**
     * Runs one attempt of a save from the step alone: fetches as {@link #run} does and commits what the step returns
     * for the tip of the target branch, its view holding no edit of a draft. No draft and none of its records below
     * {@code refs/applied/} and {@code refs/applying/} is read, written or deleted, whatever the end of the attempt.
     * Without the target branch the attempt is the passed-on {@link GitOutcome#NOT_FOUND} with the detail
     * {@value #NO_TARGET_BRANCH} and calls no step: such a save creates no branch. Edits that leave the tree of the
     * tip as it is are {@link SaveResult.Saved} with that tip, no commit written. Of two edits of one path the later
     * one counts, as in {@link #run}.
     *
     * @param request the save, without a draft reference and with its step
     * @param drafted the signing, without a draft ({@link #undrafted})
     * @return the result of the save, or empty when the push lost its lease and the next attempt starts from the
     *         fetch
     */
    Optional<SaveResult> runStep(SaveRequest request, Drafted drafted) {
        Repository repository = clone.repository();
        SaveStep step = Objects.requireNonNull(request.step(), "step");
        try {
            // as in run: the fault of another branch does not end the save
            var fetched = hold.fetchFor(request.updates(), request.target());
            if (!fetched.isOk()) {
                return Optional.of(SaveResult.NotSaved.of(fetched));
            }
            Optional<String> held = hold.held(request.target()).map(BranchHold::refusal);
            if (held.isPresent()) {
                return Optional.of(new SaveResult.NotSaved(StoreOutcome.REFUSED, held.get()));
            }
            Base base = base(repository, request);
            @Nullable ObjectId tip = base.commit();
            if (tip == null || ObjectId.zeroId().equals(base.lease())) {
                return Optional.of(notSaved(GitOutcome.NOT_FOUND, NO_TARGET_BRANCH));
            }
            try (RevWalk walk = RepositoryReader.walk(repository)) {
                RevCommit baseCommit = RepositoryReader.parseCommit(walk, tip);
                var stepped = step(request, step, new SaveTrees.View(repository, baseCommit, List.of()));
                SaveResult.@Nullable NotSaved ended = stepped.ended();
                if (ended != null) {
                    return Optional.of(ended);
                }
                List<GitTreeEdit> edits = merge(List.of(), Objects.requireNonNull(stepped.edits()));
                List<String> overlapping = SaveTrees.overlapping(repository, edits, baseCommit);
                if (!overlapping.isEmpty()) {
                    return Optional.of(new SaveResult.Conflicting(overlapping));
                }
                return apply(request, drafted, base, edits, stepped.puts());
            }
        } catch (IOException e) {
            return Optional.of(failed(request, e));
        }
    }

    /**
     * Runs one attempt on the draft commit the save started with: fetches, pruning the mirrored references the remote
     * deleted, and applies the draft's changes onto the fetched base.
     *
     * @param request the save
     * @param drafted the draft and its signing
     * @return the result of the save, or empty when the push lost its lease and the next attempt starts from the
     *         fetch
     */
    Optional<SaveResult> run(SaveRequest request, Drafted drafted) {
        Repository repository = clone.repository();
        try {
            // the fault of another branch does not end the save: every other branch was fetched and held
            var fetched = hold.fetchFor(request.updates(), request.target());
            if (!fetched.isOk()) {
                return Optional.of(SaveResult.NotSaved.of(fetched));
            }
            Optional<String> held = hold.held(request.target()).map(BranchHold::refusal);
            if (held.isPresent()) {
                return Optional.of(new SaveResult.NotSaved(StoreOutcome.REFUSED, held.get()));
            }
            Optional<String> startFault = startFault(repository, request);
            if (startFault.isPresent()) {
                return Optional.of(notSaved(GitOutcome.FAILED, startFault.get()));
            }
            Base base = base(repository, request);
            try (RevWalk walk = RepositoryReader.walk(repository)) {
                ObjectId draft = Objects.requireNonNull(drafted.draft(), "draft");
                String draftRef = Objects.requireNonNull(request.draft(), "draftRef");
                RevCommit draftCommit = RepositoryReader.parseCommit(walk, draft);
                @Nullable ObjectId baseId = base.commit();
                @Nullable RevCommit baseCommit = baseId == null ? null : RepositoryReader.parseCommit(walk, baseId);
                // read by every attempt: a former one may have written the applied-draft reference
                AppliedDrafts.Records records = AppliedDrafts.records(repository, draftRef);
                @Nullable ObjectId applied = AppliedDrafts.newest(repository, draftCommit, baseCommit, records);
                if (applied != null && !applied.equals(records.applied())
                        && !setApplied(StoreReferences.applied(draftRef), applied)) {
                    // the step may read the reference as well: with an older one it would take back what a save applied
                    return Optional.of(notSaved(GitOutcome.FAILED, request.target() + NOT_RECORDED));
                }
                var changes = SaveTrees.changes(repository, draftCommit, baseCommit, applied);
                if (!changes.isOk()) {
                    return Optional.of(passedOn(changes));
                }
                List<PathChange> changed = Objects.requireNonNull(changes.value());
                // the caller's own commits the branch holds unseen: no conflict of a repeat, and told to its step
                List<RevCommit> own = ownSaves(repository, walk, draftCommit, baseCommit, records);
                List<String> conflicts = SaveTrees.conflicts(repository, changed, request.expected(), baseCommit,
                        own);
                if (!conflicts.isEmpty()) {
                    return Optional.of(new SaveResult.Conflicting(conflicts));
                }
                if (changed.isEmpty() && !onlyTheStep(request, records, applied, base)) {
                    return Optional.of(unchanged(request, drafted, base));
                }
                var edited = SaveTrees.edits(repository, changed, draftCommit.getTree());
                if (!edited.isOk()) {
                    return Optional.of(SaveResult.NotSaved.of(edited));
                }
                return applyWithStep(request, drafted, new Based(base, baseCommit),
                        Objects.requireNonNull(edited.value()), own);
            }
        } catch (IOException e) {
            return Optional.of(failed(request, e));
        }
    }

    /**
     * The base of an attempt: its lease and the parsed commit of its tip.
     *
     * @param base   the base
     * @param commit the commit of its tip; {@code null} for an absent target branch
     */
    private record Based(Base base, @Nullable RevCommit commit) {
    }

    /** The caller's own save commits the base holds unseen ({@link AppliedDrafts#published}), parsed. */
    private static List<RevCommit> ownSaves(Repository repository, RevWalk walk, RevCommit draft,
            @Nullable RevCommit base, AppliedDrafts.Records records) throws IOException {
        List<RevCommit> own = new ArrayList<>();
        for (ObjectId save : AppliedDrafts.published(repository, draft, base, records)) {
            own.add(RepositoryReader.parseCommit(walk, save));
        }
        return own;
    }

    /**
     * Applies the edits of the draft with those of the step of the save, or alone for a save without a step. The step
     * learns the newest of the caller's own unseen save commits as its former save ({@link SaveTrees#former}). The
     * expected blob ids of the paths the step touches are compared once its edits are known
     * ({@link SaveTrees#unexpected}).
     *
     * @param request the save
     * @param drafted the draft and its signing
     * @param based   the base of the attempt
     * @param edits   the edits of the draft
     * @param own     the caller's own save commits the base holds unseen, each before the ones that descend from it
     * @return the result of the save, or empty when the push lost its lease
     * @throws IOException if a tree or a commit cannot be read
     */
    private Optional<SaveResult> applyWithStep(SaveRequest request, Drafted drafted, Based based,
            List<GitTreeEdit> edits, List<RevCommit> own) throws IOException {
        Repository repository = clone.repository();
        @Nullable SaveStep step = request.step();
        if (step == null) {
            return apply(request, drafted, based.base(), edits, SaveBinaries.Puts.NONE);
        }
        SaveStep.@Nullable FormerSave former = null;
        if (!own.isEmpty()) {
            var read = SaveTrees.former(repository, own.getLast());
            if (!read.isOk()) {
                return Optional.of(passedOn(read));
            }
            former = read.value();
        }
        var stepped = step(request, step, new SaveTrees.View(repository, based.commit(), edits, former));
        SaveResult.@Nullable NotSaved ended = stepped.ended();
        if (ended != null) {
            return Optional.of(ended);
        }
        List<GitTreeEdit> ofTheStep = Objects.requireNonNull(stepped.edits());
        List<GitTreeEdit> merged = merge(edits, ofTheStep);
        Set<String> conflicts = new TreeSet<>(SaveTrees.overlapping(repository, merged, based.commit()));
        conflicts.addAll(SaveTrees.unexpected(repository, ofTheStep, request.expected(), based.commit(), own));
        if (!conflicts.isEmpty()) {
            return Optional.of(new SaveResult.Conflicting(List.copyOf(conflicts)));
        }
        return apply(request, drafted, based.base(), merged, stepped.puts());
    }

    /**
     * The failure of an I/O error: the target and the class of the error, never its message.
     *
     * @param request the save
     * @param e       the error
     * @return the passed-on {@link GitOutcome#FAILED} naming the target and the simple class name of the error
     */
    SaveResult failed(SaveRequest request, IOException e) {
        LOGGER.debug("I/O failure of a save in %s: %s", clone.alias(), e.getClass().getSimpleName());
        return notSaved(GitOutcome.FAILED, request.target() + ": " + e.getClass().getSimpleName());
    }

    /**
     * Calls the per-attempt step. A refusal ends the save with the outcome it carries, {@link StoreOutcome#REFUSED} by
     * default, and the fixed detail {@code <target>}{@value #STEP_REFUSED}; an
     * {@link UncheckedIOException}, thrown by the store's own {@link SaveTrees.View} for a blob of the attempt it
     * cannot read or by the step for its own I/O failure, with the passed-on {@link GitOutcome#FAILED}, naming its class
     * by {@link Class#getName()} only and attaching no throwable to a log record. Every other exception of the step, a
     * {@link NullPointerException} for a step that returned no outcome included, propagates unchanged to the caller of
     * the save before anything was pushed; the locks of the save are released by their {@code finally} paths.
     */
    private Stepped step(SaveRequest request, SaveStep step, SaveTrees.View view) {
        SaveStep.Outcome outcome;
        StoreResult<List<GitTreeEdit>> moved = StoreResult.ok(List.of());
        try {
            outcome = Objects.requireNonNull(step.apply(view), "the step returned no outcome");
            if (outcome instanceof SaveStep.Edits stepEdits) {
                moved = moved(view, stepEdits);
            }
        } catch (UncheckedIOException e) {
            String type = e.getClass().getName();
            LOGGER.debug("The save step of a save in %s failed to read or write: %s", clone.alias(), type);
            return new Stepped(null, notSaved(GitOutcome.FAILED, request.target() + STEP_FAILED + type),
                    SaveBinaries.Puts.NONE);
        }
        if (!moved.isOk()) {
            return new Stepped(null, SaveResult.NotSaved.of(moved), SaveBinaries.Puts.NONE);
        }
        List<GitTreeEdit> moves = Objects.requireNonNull(moved.value());
        return switch (outcome) {
            case SaveStep.Edits stepEdits -> stepped(request.session().resolve(stepEdits.edits(), stepEdits.binaries()),
                    moves);
            case SaveStep.Refusal(StoreOutcome refused) -> new Stepped(null,
                    new SaveResult.NotSaved(refused, request.target() + STEP_REFUSED), SaveBinaries.Puts.NONE);
        };
    }

    /**
     * The edits of the moves of a step ({@link SaveStep.Edits#moves()}): per move the file the produced tree of the
     * attempt holds at the source, put at the destination with its mode and by its blob id
     * ({@link SaveTrees.View#relocated}), and the deletion of the source. No blob is read.
     *
     * @param view  the view of the attempt
     * @param edits the edits of the step
     * @return {@link StoreOutcome#OK} with the edits of the moves, none for a step without moves;
     *         {@link StoreOutcome#MALFORMED} with {@value #MOVE_TWICE} for a path a move shares with an edit, a binary
     *         or another move, and with {@value #MOVE_NO_FILE} for a source that holds no file
     * @throws UncheckedIOException if the view cannot read a tree of the tip
     */
    private static StoreResult<List<GitTreeEdit>> moved(SaveTrees.View view, SaveStep.Edits edits) {
        if (edits.moves().isEmpty()) {
            return StoreResult.ok(List.of());
        }
        Set<String> named = new HashSet<>(edits.binaries().keySet());
        edits.edits().forEach(edit -> named.add(edit.path()));
        List<GitTreeEdit> moves = new ArrayList<>(edits.moves().size() * 2);
        for (Map.Entry<String, String> move : edits.moves().entrySet()) {
            if (!named.add(move.getKey()) || !named.add(move.getValue())) {
                return StoreResult.of(StoreOutcome.MALFORMED, MOVE_TWICE);
            }
            Optional<GitTreeEdit> put = view.relocated(move.getKey(), move.getValue());
            if (put.isEmpty()) {
                return StoreResult.of(StoreOutcome.MALFORMED, MOVE_NO_FILE);
            }
            moves.add(put.get());
            moves.add(new GitTreeEdit.Delete(move.getKey()));
        }
        return StoreResult.ok(moves);
    }

    /**
     * The step's edits with its binaries resolved by the save's session ({@link SaveBinaries.Session#resolve}): the
     * edits followed by a put by blob id per binary and by the edits of its moves, or the refusal that ends the save;
     * nothing is written.
     */
    private static Stepped stepped(StoreResult<SaveBinaries.Puts> resolved, List<GitTreeEdit> moves) {
        if (!resolved.isOk()) {
            return new Stepped(null, SaveResult.NotSaved.of(resolved), SaveBinaries.Puts.NONE);
        }
        SaveBinaries.Puts puts = Objects.requireNonNull(resolved.value());
        List<GitTreeEdit> all = new ArrayList<>(puts.edits());
        all.addAll(moves);
        return new Stepped(all, null, puts);
    }

    /**
     * The edits of the save commit: the draft's edits, each replaced by the step's edit of the same path, followed by
     * the step's edits of every other path. The step names each path once ({@link #stepped}).
     */
    private static List<GitTreeEdit> merge(List<GitTreeEdit> draftEdits, List<GitTreeEdit> stepEdits) {
        Map<String, GitTreeEdit> merged = new LinkedHashMap<>();
        draftEdits.forEach(edit -> merged.put(edit.path(), edit));
        stepEdits.forEach(edit -> merged.put(edit.path(), edit));
        return List.copyOf(merged.values());
    }

    /**
     * Whether a save without changes of its draft runs its step all the same: a former save applied every change of
     * the draft and could not settle it, so this save is another call of the caller and its step has not run. The
     * draft is the commit that save applied, or a later one that changes no path, as a caller writes who stages the
     * same edits again. The step decides from the tip it sees, which holds what the step of the former save wrote.
     * The record written before the push of the former save tells such a draft. Not without the target branch: the
     * commit would create it without the content of the draft.
     */
    private static boolean onlyTheStep(SaveRequest request, AppliedDrafts.Records records,
            @Nullable ObjectId applied, Base base) {
        return request.step() != null && applied != null
                && records.applying().containsValue(applied) && !ObjectId.zeroId().equals(base.lease());
    }

    /**
     * Writes the signed, trailer-carrying save commit, pushes it with the lease and, once accepted, moves the local
     * branch and settles the draft. Before the push a save of a draft records the draft commit it applies under the id of
     * the save commit ({@link #recordApplying}); without that record nothing is pushed. A save from the step alone
     * has no draft and writes no record. A write that failed because the signing
     * key source did not sign ends the save with the outcome of the source. A local branch that cannot be moved after the remote accepted the commit does not undo
     * the save: it is logged by the class of the error only, and the next fetch mirrors the remote branch into the
     * clone. Once the push was accepted, the step's binaries are consumed and their upload references deleted
     * ({@link SaveBinaries.Session#consume}). A push that ended as the passed-on {@link GitOutcome#FAILED} or
     * {@link GitOutcome#UNREACHABLE} may have been published without an acknowledgment ({@link #publishedUnseen}), so
     * the step's binaries are retired: their handles are refused, their references kept
     * ({@link SaveBinaries.Session#retire}); a lost lease or a rejection leaves them usable. Edits
     * that leave the target as it is settle the draft without a commit;
     * when that result is {@link SaveResult.Saved}, the step's binaries are consumed the same way, and a
     * {@link SaveResult.NotSaved} leaves them usable. An edit of a per-key collection outside its readable key, of the
     * draft or of the step, ends the save as {@link StoreOutcome#MALFORMED} before a commit is written (GDR-STORE-29).
     */
    private Optional<SaveResult> apply(SaveRequest request, Drafted drafted, Base base, List<GitTreeEdit> edits,
            SaveBinaries.Puts puts) throws IOException {
        if (!edits.stream().allMatch(edit -> DocumentPaths.isWritable(request.key(), edit.path()))) {
            return Optional.of(new SaveResult.NotSaved(StoreOutcome.MALFORMED, DocumentPaths.OUTSIDE_KEY));
        }
        if (leavesTargetAsItIs(clone.repository(), base, edits)) {
            SaveResult same = unchanged(request, drafted, base);
            if (same instanceof SaveResult.Saved) {
                request.session().consume(puts);
            }
            return Optional.of(same);
        }
        var prepared = drafted.signing().get();
        if (!prepared.isOk()) {
            return Optional.of(SaveResult.NotSaved.of(prepared));
        }
        CommitSignatures.Prepared signing = Objects.requireNonNull(prepared.value());
        var now = committing.clock().instant();
        CommitIdentities identities = committing.identities();
        var metadata = new GitCommitMetadata(identities.author(request.author(), now), identities.committer(now),
                request.message(), signing.signing());
        @Nullable ObjectId parent = base.commit();
        List<String> parents = parent == null ? List.of() : List.of(parent.name());
        GitResult<String> written = writer.write(clone.repository(), parents, metadata, edits);
        if (!written.isOk()) {
            Optional<StoreResult<Void>> unsigned = committing.signatures().outcomeOf(written, signing,
                    request.target());
            return Optional.of(unsigned.<SaveResult>map(SaveResult.NotSaved::of)
                    .orElseGet(() -> notWritten(written, request.target())));
        }
        String commit = Objects.requireNonNull(written.value());
        // a commit the hold of every other instance would hold the target before is never published
        var checked = hold.beforePush(request.target(), ObjectId.fromString(commit));
        if (!checked.isOk()) {
            return Optional.of(SaveResult.NotSaved.of(checked));
        }
        Optional<String> refusal = Objects.requireNonNull(checked.value());
        if (refusal.isPresent()) {
            LOGGER.debug("A save in %s is refused: its commit or its history would be held", clone.alias());
            return Optional.of(new SaveResult.NotSaved(StoreOutcome.REFUSED, refusal.get()));
        }
        return publish(request, drafted, base, commit, puts);
    }

    /**
     * Records the draft commit the save applies and pushes the save commit with the lease; empty when the push lost it.
     */
    private Optional<SaveResult> publish(SaveRequest request, Drafted drafted, Base base, String commit,
            SaveBinaries.Puts puts) {
        @Nullable String draftRef = request.draft();
        @Nullable ObjectId draft = drafted.draft();
        if (draftRef != null && draft != null && !recordApplying(draftRef, commit, draft)) {
            return Optional.of(notSaved(GitOutcome.FAILED, request.target() + NOT_RECORDED));
        }
        var pushed = operations.push(PushInput.builder().root(clone.gitDir()).remote(StoreReferences.ORIGIN)
                .localRef(commit).remoteRef(request.target()).expectedRemoteHead(base.lease().name())
                .credentials(user.credentials()).build());
        // git-core reports a leased push that lost a race on the remote reference as LEASE_REFUSED. That is an
        // advertisement that already shows another head, or a refusal worded as one of the lost-race messages of
        // JGitRepositoryOperations. A stale lock or a permanent failure worded "failed to update ref" is LEASE_REFUSED
        // too and retried until the attempts run out (git-core design GDR-CORE-7). Any other REJECTED ends the save at
        // once.
        if (draftRef != null && !pushed.isOk() && !publishedUnseen(pushed.outcome())) {
            // published nothing: the record names a save commit no branch will hold
            delete(StoreReferences.applyingPrefix(draftRef) + commit);
        }
        if (pushed.outcome() == GitOutcome.LEASE_REFUSED) {
            return Optional.empty();
        }
        if (!pushed.isOk()) {
            // a FAILED or UNREACHABLE push may have reached the remote although its acknowledgment did not; git-core
            // reports a lost acknowledgment like a connection that failed before any command was sent. The step's
            // handles are refused from now on, and their references stay for the draft expiry. A REJECTED push
            // published nothing. The record of the applied draft stays for the next save, which finds the commit on the
            // target branch or not.
            if (publishedUnseen(pushed.outcome())) {
                request.session().retire(puts);
            }
            return Optional.of(passedOn(pushed));
        }
        return Optional.of(accepted(request, drafted, base, commit, puts));
    }

    /**
     * Follows an accepted push: moves the fetched reference and the local target branch, settles the draft and consumes
     * the step's binaries. The save is {@link SaveResult.Saved} whatever of it fails.
     */
    private SaveResult accepted(SaveRequest request, Drafted drafted, Base base, String commit, SaveBinaries.Puts puts) {
        request.updates().add(StoreEvents.Update.pushed(request.target(), base.lease().name(), commit));
        try {
            hold.pushed(request.target(), ObjectId.fromString(commit));
        } catch (IOException e) {
            // the accepted push stays: the branch moves on below, the next fetch writes the fetched reference from
            // the remote, and an open before it records the branch's tip as fetched (BranchHold.open)
            LOGGER.debug("The fetched reference of a branch in %s was not moved: %s", clone.alias(),
                    e.getClass().getSimpleName());
        }
        try {
            moveLocal(request.target(), base.localExpected(), ObjectId.fromString(commit));
        } catch (IOException e) {
            String type = e.getClass().getSimpleName();
            LOGGER.debug("A local branch in %s was not moved after the accepted save: %s", clone.alias(), type);
            LOGGER.warn(GitStoreLogMessages.WARN.LOCAL_BRANCH_NOT_MOVED, clone.alias(), request.target(), type);
        }
        if (!settled(request, drafted)) {
            // the record written before the push stays, and the next save brings the applied-draft reference up to date
            LOGGER.debug("The applied-draft reference of a save in %s is out of date", clone.alias());
        }
        request.session().consume(puts);
        return new SaveResult.Saved(commit);
    }

    /**
     * Whether a push that did not succeed may still have been published: {@link GitOutcome#FAILED}, and
     * {@link GitOutcome#UNREACHABLE}, which {@code git-core} reports for every transport failure that is no refused
     * authentication, a lost acknowledgment after the remote took the update included (GDR-CORE-7). A refusal of the
     * remote, {@link GitOutcome#LEASE_REFUSED} or {@link GitOutcome#REJECTED}, published nothing; every other outcome
     * keeps the handles usable as well.
     *
     * @param outcome the outcome of the push
     * @return {@code true} if the remote may hold the pushed commit unseen, so the step's handles are retired
     */
    private static boolean publishedUnseen(GitOutcome outcome) {
        return outcome == GitOutcome.FAILED || outcome == GitOutcome.UNREACHABLE;
    }

    /**
     * Whether the commit of the edits would hold the tree the target branch already holds: the branch exists and the
     * edits leave the tree of its tip as it is ({@link SaveTrees#leavesTreeAsItIs}). Without the target branch the save
     * commit creates it, so it is written whatever its tree.
     */
    private static boolean leavesTargetAsItIs(Repository repository, Base base, List<GitTreeEdit> edits)
            throws IOException {
        @Nullable ObjectId tip = base.commit();
        if (tip == null || ObjectId.zeroId().equals(base.lease())) {
            return false;
        }
        return SaveTrees.leavesTreeAsItIs(repository, tip, edits);
    }

    /**
     * A save that changes nothing: a draft without changes, or edits that leave the tree of the target branch as it is.
     * On an existing target branch it is saved as the branch tip itself, with no commit and no push, and the draft is
     * settled; without the target branch, which only a draft without changes reaches, nothing is saved and the draft
     * is kept, because no branch exists that a {@link SaveResult.Saved} could name. A draft that is neither deleted nor
     * recorded as applied is not saved either: nothing was published, and the next save applies it again.
     */
    private SaveResult unchanged(SaveRequest request, Drafted drafted, Base base) {
        @Nullable ObjectId tip = base.commit();
        if (tip == null || ObjectId.zeroId().equals(base.lease())) {
            return notSaved(GitOutcome.NOT_FOUND, NOTHING_TO_SAVE);
        }
        return settled(request, drafted) ? new SaveResult.Saved(tip.name())
                : notSaved(GitOutcome.FAILED, request.target() + NOT_RECORDED);
    }

    /**
     * Settles the draft of a save ({@link #settle}); a save from the step alone has none and settles nothing.
     *
     * @return whether there is no draft to settle or the draft is settled
     */
    private boolean settled(SaveRequest request, Drafted drafted) {
        @Nullable String draftRef = request.draft();
        @Nullable ObjectId draft = drafted.draft();
        return draftRef == null || draft == null || settle(draftRef, draft);
    }

    /**
     * The base of an attempt: the local tip of the target branch, else of the branch it starts at ({@code main}, or
     * none for a branch that starts empty) with the zero-id lease, else nothing with the zero-id lease. The fetch before has pruned a target branch the remote deleted.
     */
    private static Base base(Repository repository, SaveRequest request) throws IOException {
        @Nullable ObjectId tip = tip(repository, request.target());
        if (tip != null) {
            return new Base(tip, tip, tip);
        }
        @Nullable String startBranch = StoreReferences.start(request.key()).orElse(null);
        @Nullable ObjectId start = startBranch == null ? null : tip(repository, startBranch);
        return new Base(start, ObjectId.zeroId(), ObjectId.zeroId());
    }

    /** The commit a reference stands at, by the checked lookup: a file that is no reference ends it, never "none". */
    private static @Nullable ObjectId tip(Repository repository, String ref) throws IOException {
        return RepositoryReader.reference(repository, ref).map(Ref::getObjectId).orElse(null);
    }

    /**
     * The fault of the branch a target branch without a tip starts at: a branch the hold could not check is no base
     * of a new branch.
     */
    private Optional<String> startFault(Repository repository, SaveRequest request) throws IOException {
        if (tip(repository, request.target()) != null) {
            return Optional.empty();
        }
        return StoreReferences.start(request.key()).flatMap(hold::fault);
    }

    /**
     * Moves the local target branch to the accepted commit, expecting the base. A failed move changes nothing the
     * remote holds; the next fetch mirrors the remote branch into the clone.
     */
    private void moveLocal(String target, ObjectId expected, ObjectId commit) throws IOException {
        RefUpdate update = clone.repository().updateRef(target);
        update.setExpectedOldObjectId(expected);
        update.setNewObjectId(commit);
        update.disableRefLog();
        RefUpdate.Result result = RepositoryReader.update(clone.repository(), update);
        if (result != RefUpdate.Result.NEW && result != RefUpdate.Result.FAST_FORWARD) {
            LOGGER.debug("A local branch in %s was not moved after the accepted save: %s", clone.alias(), result);
        }
    }

    /**
     * Settles the draft after a save: deletes it by compare-and-delete, expecting the applied draft commit, together
     * with its applied-draft reference. A draft that is kept, because it moved meanwhile or could not be deleted, gets
     * its applied-draft reference set to the applied commit, so its next save applies only what it changed since. The
     * records written before a push ({@link #recordApplying}) are deleted once one of the two succeeded, never before.
     *
     * @return whether the draft is deleted or its applied-draft reference names the applied commit; {@code false} for a
     *         reference that is out of date, which the next save learns from the record of this one
     */
    private boolean settle(String draftRef, ObjectId applied) {
        String appliedRef = StoreReferences.applied(draftRef);
        var deleted = updater.compareAndDelete(clone.repository(), draftRef, applied.name(), attempts);
        if (deleted.isOk()) {
            // a reference left behind names a commit no later draft descends from
            delete(appliedRef);
        } else {
            LOGGER.debug("The draft was kept after the save: %s", deleted.outcome());
            if (!setApplied(appliedRef, applied)) {
                return false;
            }
        }
        try {
            for (Ref ref : RepositoryReader.references(clone.repository(), StoreReferences.applyingPrefix(draftRef))) {
                delete(ref.getName());
            }
        } catch (IOException e) {
            // a record left behind names a draft commit at or before the one applied
            LOGGER.debug("The records of a settled draft were not deleted: %s", e.getClass().getSimpleName());
        }
        return true;
    }

    /**
     * Records, before the push, the draft commit a save commit applies: the reference
     * {@code refs/applying/<pseudonym>/<collection>/<id>/<save commit id>} at the draft commit. It is written before the
     * remote can accept the commit, so whatever ends the save afterwards, a failed write of the applied-draft reference,
     * a lost acknowledgment or the end of the process, the next save finds the save commit on the target branch and
     * applies nothing of the recorded draft commit again.
     */
    private boolean recordApplying(String draftRef, String commit, ObjectId draft) {
        return write(StoreReferences.applyingPrefix(draftRef) + commit, draft);
    }

    /**
     * Points the applied-draft reference at the commit. Only a save under the draft and transport locks and the expiry
     * under the exclusive lock write it, so the update is forced.
     *
     * @return whether the reference names the commit; {@code false} leaves it out of date, which no save takes for the
     *         state of the draft: the record of the save that applied the commit stays ({@link #recordApplying}), and the next
     *         save writes the reference first or ends without applying anything
     */
    private boolean setApplied(String appliedRef, ObjectId commit) {
        return write(appliedRef, commit);
    }

    /** Points a clone-only reference at a commit, forced and without a reflog; a failure is logged and returned. */
    private boolean write(String ref, ObjectId commit) {
        Repository repository = clone.repository();
        try {
            RefUpdate update = repository.updateRef(ref);
            update.setForceUpdate(true);
            update.disableRefLog();
            update.setNewObjectId(commit);
            RefUpdate.Result result = RepositoryReader.update(repository, update);
            boolean written = switch (result) {
                case NEW, FORCED, FAST_FORWARD, NO_CHANGE -> true;
                default -> false;
            };
            if (!written) {
                LOGGER.debug("A reference of an applied draft was not written: %s", result);
            }
            return written;
        } catch (IOException e) {
            LOGGER.debug("A reference of an applied draft was not written: %s", e.getClass().getSimpleName());
            return false;
        }
    }

    /** Deletes a clone-only reference, if there is one, best effort: a failure is logged only. */
    private void delete(String ref) {
        Repository repository = clone.repository();
        try {
            if (RepositoryReader.reference(repository, ref).orElse(null) == null) {
                return;
            }
            RefUpdate update = repository.updateRef(ref);
            update.setForceUpdate(true);
            update.disableRefLog();
            RefUpdate.Result result = RepositoryReader.delete(repository, update);
            LOGGER.debug("A reference of an applied draft was deleted: %s", result);
        } catch (IOException e) {
            LOGGER.debug("A reference of an applied draft was not deleted: %s", e.getClass().getSimpleName());
        }
    }

    /**
     * A save that was not saved with a passed-on outcome of {@code git-core}.
     *
     * @param outcome the outcome
     * @param detail  the detail
     * @return the result
     */
    static SaveResult.NotSaved notSaved(GitOutcome outcome, String detail) {
        return new SaveResult.NotSaved(new StoreResult.PassedOn(outcome), detail);
    }

    /** A commit that was not written: refused when its tree would be above the bound, else the outcome passed on. */
    private static SaveResult.NotSaved notWritten(GitResult<?> written, String target) {
        return BoundedTrees.refusedByBound(written.outcome(), written.detail())
                ? new SaveResult.NotSaved(StoreOutcome.REFUSED, target + BranchHold.TREE_ABOVE_BOUND)
                : passedOn(written);
    }

    private static SaveResult.NotSaved passedOn(GitResult<?> result) {
        GitOutcome outcome = result.outcome();
        @Nullable String detail = result.detail();
        String shown = detail == null ? outcome.name() : detail;
        return new SaveResult.NotSaved(new StoreResult.PassedOn(outcome), shown);
    }

    /**
     * The draft a save works on and its signing, both read once at its start.
     *
     * @param draft   the draft commit every attempt applies; {@code null} for a save from the step alone
     * @param signing the signing, prepared by the first attempt that writes a commit and re-used by the later ones
     */
    record Drafted(@Nullable ObjectId draft, CommitSignatures.Lazy signing) {
    }

    /**
     * What the per-attempt step decided: the edits to add, or the result that ends the save.
     *
     * @param edits the step's edits, its binaries as puts by blob id included; {@code null} when the save ended
     * @param ended the result that ends the save; {@code null} when the step returned edits
     * @param puts  the step's resolved binaries, consumed once the save is saved
     */
    private record Stepped(@Nullable List<GitTreeEdit> edits, SaveResult.@Nullable NotSaved ended,
    SaveBinaries.Puts puts) {
    }

    /**
     * The base of an attempt.
     *
     * @param commit        the parent of the save commit; {@code null} for a root commit
     * @param lease         the id the remote target branch is expected at, the zero id for an absent branch
     * @param localExpected the id the local target branch is expected at when it moves, the zero id for an absent one
     */
    private record Base(@Nullable ObjectId commit, ObjectId lease, ObjectId localExpected) {
    }
}
