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
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;


import de.cuioss.git.document.core.GitNotes;
import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * The anchoring engine of one bare clone (GDR-STORE-15, GDR-STORE-16, GDR-STORE-17): without an active provider it
 * does nothing; with one, a due check decides which subjects are anchored and when, and asks the provider only to
 * obtain proofs.
 * <p>
 * A due check runs under the anchoring lock of the clone, so two due checks never request a proof for the same subject,
 * and in three phases:
 * <ol>
 * <li>under the shared side of the maintenance lock and the transport lock: a fetch through the {@link BranchHold} of
 * the clone that prunes and moves every branch to its checked tip; the push of the tag of a checkpoint and of the note
 * of a proof an earlier due check kept because its push failed; a new checkpoint when one is due
 * ({@link Checkpoints#due}), no kept checkpoint waits for its tag push and no branch of the clone is held
 * (GDR-STORE-26), since a checkpoint lists the branches of the clone; and
 * the pending subjects, derived from Git state only: the commit of every version (unless {@code anchor.versions}
 * is {@code false}) and every checkpoint without a note in the notes reference of the provider as the fetch mirrored
 * it, oldest commit time first;</li>
 * <li>without any lock of the clone: the provider obtains the proof of each pending subject in turn, with the commit time
 * of the subject and the newest proof as {@code previous}: the newest proof of the notes history
 * ({@link AnchorNotes#current}), or the proof published just before in the same due check; a notes history whose
 * newest proof cannot be identified ends the due check in phase one, so no proof is built on it;</li>
 * <li>under the shared side and the transport lock again, per proof: the proof is kept under its local-only reference,
 * its note written onto the notes tip the proof extends and pushed with that tip as the lease
 * ({@link AnchorNotes#publish}). A tip that moved meanwhile, for example by a fetch that brought the note of another
 * clone, ends the due check before the next subject, so no proof forks the chain; the next due check asks again with
 * the newest proof.</li>
 * </ol>
 * The order of the locks is the anchoring lock, the shared side of the maintenance lock, the transport lock; a save, a
 * finalize and a fetch take no anchoring lock, so no cycle arises, and a slow provider holds no lock a save needs. A
 * refusal of the provider or a failed push leaves the subject pending, ends the due check, is logged once with the
 * alias and the reason, a failed push as {@code GIT_STORE-112} by the part that pushed and every other failure
 * as {@code GIT_STORE-111}, and is retried by the next due check. The reason is the outcome and, after a colon, its
 * detail when the store may pass it on: a detail of the store itself, or one the provider declares
 * ({@link AnchorProvider#refusalDetails()}); every other detail of a provider is dropped, since it is not trusted with
 * a secret. The same reason reaches the caller in {@link StoreWriter.Anchoring#reason()}.
 * <p>
 * A due checkpoint that is not made is told: one whose list of references is above {@link ExplicitSave#BLOB_LIMIT},
 * the most its own reader takes, is not written, logged as {@code GIT_STORE-118}, and the due check goes on, since the
 * next one meets the same list; one whose commit could not be written or kept, or whose local tag could not be
 * written, is logged as {@code GIT_STORE-118} and ends the due check as {@link StoreOutcome#INCOMPLETE} with a detail
 * once the proofs of the pending subjects were asked for, since no later due check repairs it while its cause
 * remains. A provider that returns an empty proof is refused
 * like one that returns none, and so is one whose proof is larger than {@link #PROOF_LIMIT}, before it is kept or
 * published, since its note would exceed the read bound of every note.
 * <p>
 * An exception of the provider is not caught: it ends the due check with the subject pending and propagates to the
 * caller of {@link StoreWriter#anchor()}, or to the executor of the periodic anchoring, which ends that schedule. It
 * never reaches the caller of a save, a finalize or a fetch, which hand their due check to the executor of the
 * registered schedule. Phase one fetches through the hold of the branches ({@link BranchHold#fetch}), whose
 * non-success ends the due check unchanged: the passed-on outcome of the fetch, that of reading a configured
 * {@code signing.allowed-signers}, or the passed-on {@code FAILED} for a clone the hold cannot read, a malformed
 * fetched commit included, which the hold reads while a key is restricted. After that fetch an {@link IOException} of
 * the clone ends the due check as {@link StoreOutcome#INCOMPLETE} naming the class of the exception; a malformed
 * fetched commit or tree (a commit JGit cannot parse, or whose committer line it cannot read) and an object too large to
 * load are such an exception, the {@code CorruptObjectException} that {@link RepositoryReader} of {@code git-core}
 * converts JGit's unchecked failure into, so the engine keeps no conversion of its own; the forced update of a kept
 * checkpoint reference at such a commit is one too, while the deletion of a stale kept reference deletes it whatever
 * commit it stands on. Either way the due check ends with a result, so a periodic anchoring goes on; every other exception
 * propagates. The reference updates of the fetch of a due check are handed to the
 * events of the clone ({@link StoreEvents}) once every lock was released, as those of every other fetch, also when the
 * due check ended early or by an exception.
 */
final class AnchorEngine {

    private static final CuiLogger LOGGER = new CuiLogger(AnchorEngine.class);

    /** The detail of a due check of a closed clone ({@link StoreClone#close()}). */
    static final String CLOSED = "anchor: the writer is closed";

    /**
     * The detail of a due check requested from a thread that holds a lock of the clone
     * ({@link RepositoryGuard#insideCallback()}): a callback that called {@link StoreWriter#anchor()} inside the
     * operation that called it.
     */
    static final String ANCHOR_IN_CALLBACK = "anchor: refused inside a callback that holds a lock of the clone";

    /** The detail, after the notes reference, of a kept proof whose push failed again. */
    static final String KEPT_NOT_PUSHED = ": a kept proof was not pushed";

    /** The detail, after the notes reference, of notes that hold the most notes while a subject is pending. */
    static final String NOTES_FULL = ": " + GitNotes.MAX_NOTES + " notes, the most of a notes tree, nothing is anchored";

    /** The detail, after the notes reference, of a kept proof whose publication failed before its push. */
    static final String KEPT_NOT_PUBLISHED = ": a kept proof was not published";

    /** The prefix of a detail of the anchoring that names the class of an exception. */
    private static final String DETAIL = "anchor: ";

    /** The reason, after the outcome, of a refusal whose detail the provider does not declare. */
    static final String NO_REASON = "anchor: the provider declares no such detail";

    /** The detail of a kept checkpoint whose local tag could not be written. */
    static final String CHECKPOINT_UNTAGGED = "anchor: the local tag of a kept checkpoint was not written";

    /** The detail, before the outcome, of a due checkpoint that could not be written. */
    static final String CHECKPOINT_NOT_WRITTEN = "anchor: a due checkpoint was not written: ";

    /**
     * The detail of a due checkpoint no number is left for: a reader takes no tag above this number for a checkpoint.
     */
    static final String CHECKPOINTS_FULL = "anchor: the highest checkpoint number " + StoreReferences.MAX_VERSION_NUMBER
            + " is taken";

    /** Between the detail of a checkpoint that was not made and the reason a subject of that due check got no proof. */
    static final String SUBJECT_PENDING = "; a subject stays pending: ";

    /** The reason of a due checkpoint whose list of references is above {@link ExplicitSave#BLOB_LIMIT}. */
    static final String LIST_TOO_LARGE = "the list of references is above " + ExplicitSave.BLOB_LIMIT + " bytes";

    /**
     * The largest proof the store keeps and publishes: the note holds its base64 form, four bytes for every three, and
     * every read of a note is bounded by {@link ExplicitSave#BLOB_LIMIT}, so a larger proof would make the notes
     * reference unreadable to every due check and every verification.
     */
    static final int PROOF_LIMIT = ExplicitSave.BLOB_LIMIT / 4 * 3;

    /** The detail of a proof larger than {@link #PROOF_LIMIT}. */
    static final String PROOF_TOO_LARGE = "anchor: provider returned a proof larger than a note can hold";

    private final ExplicitSave.Clone clone;
    private final @Nullable AnchorProvider provider;
    private final StoreConfiguration.Anchor configuration;
    private final ExplicitSave.Committing committing;
    private final StoreEvents events;
    private final BranchHold hold;
    private final Checkpoints checkpoints;
    private final @Nullable AnchorNotes notes;

    /**
     * The anchor provider of a clone with the section {@code anchor}.
     *
     * @param provider      the active anchor provider; {@code null} when {@code anchor.provider} is absent
     * @param configuration the section {@code anchor}
     */
    record Selection(@Nullable AnchorProvider provider, StoreConfiguration.Anchor configuration) {

        /**
         * Checks the section.
         *
         * @param provider      the provider
         * @param configuration the section
         * @throws NullPointerException if {@code configuration} is {@code null}
         */
        Selection {
            Objects.requireNonNull(configuration, "configuration");
        }
    }

    /**
     * Creates the engine of a clone.
     *
     * @param clone      the bare clone
     * @param selection  the active anchor provider and the section {@code anchor}
     * @param operations the repository operations of {@code git-core}, for fetch and push
     * @param user       the technical user, committer and holder of the transport credentials
     * @param committing the identities, the signing seam and the clock of the checkpoint and notes commits
     * @param attempts   the attempts of a compare-and-swap ({@code save.max-attempts}), at least 1
     * @param events     the notification seam of the clone, for the reference updates of the fetch of a due check
     * @param hold       the hold of the branches of the clone, through which the due check fetches and which keeps
     *                   a new checkpoint from being made while a branch is held (GDR-STORE-26)
     * @throws NullPointerException if an argument is {@code null}
     */
    // the seams of one due check, each a part of the clone the opening builds once
    @SuppressWarnings("java:S107")
    AnchorEngine(ExplicitSave.Clone clone, Selection selection, RepositoryOperations operations, TechnicalUser user,
            ExplicitSave.Committing committing, int attempts, StoreEvents events, BranchHold hold) {
        this.hold = Objects.requireNonNull(hold, "hold");
        this.clone = Objects.requireNonNull(clone, "clone");
        this.provider = Objects.requireNonNull(selection, "selection").provider();
        this.configuration = selection.configuration();
        this.committing = Objects.requireNonNull(committing, "committing");
        this.events = Objects.requireNonNull(events, "events");
        this.checkpoints = new Checkpoints(clone, operations, user, committing);
        this.notes = provider == null ? null
                : new AnchorNotes(clone, provider.id(), operations, user, committing, attempts);
    }

    /**
     * Tells whether a provider is active.
     *
     * @return whether the engine anchors anything
     */
    boolean active() {
        return provider != null;
    }

    /**
     * Runs one due check. A thread that holds a lock of the clone, a {@link SaveStep}, an {@link IndexContributor}
     * under the locks of its operation or an anchor provider call, is refused before the anchoring lock is requested,
     * also without a provider: it would wait for a due check of another thread that holds the anchoring lock and waits
     * for a lock that thread holds in turn. The refusal reads the calling thread's own hold counts only, takes no lock,
     * logs nothing and emits nothing to the observers. Otherwise the closed flag of the clone is read under the
     * anchoring lock, which {@link StoreClone#close()} takes to set it, before anything else, also without a provider,
     * so a due check after the close does nothing, emits nothing to the observers, and the repository is never released
     * while one runs. For every due check that passed the closed check, the reference updates the fetch collected are
     * emitted in every case, also when the due check ended early or by an exception, and an empty list after a due
     * check that collected none.
     *
     * @param closed the closed flag of the clone
     * @return {@link StoreOutcome#OK} with the subjects anchored, those left pending and the reason the first of them
     *         got no proof, both lists empty without a provider; {@link StoreOutcome#INCOMPLETE} with
     *         {@value #CHECKPOINT_UNTAGGED}, {@value #CHECKPOINTS_FULL}, {@code anchor: <checkpoint tag>: not kept} or
     *         {@code anchor: a due checkpoint was not written: <outcome>} for a due checkpoint that was not made, after
     *         the proofs of the pending subjects were asked for, followed by {@value #SUBJECT_PENDING} and the reason
     *         when one of them got none;
     *         {@link StoreOutcome#REFUSED} with {@value #ANCHOR_IN_CALLBACK} for a calling thread that holds a lock of
     *         the clone, with or without a provider;
     *         {@link StoreOutcome#REFUSED} with {@value #CLOSED} for a closed clone, with or without a provider; or the
     *         non-success that ended the due check before any subject
     *         was asked for, for example the passed-on outcome of the fetch, the non-success of its hold ({@code FAILED}
     *         for a clone or a fetched commit the hold cannot read) or {@link StoreOutcome#INCOMPLETE} naming the class
     *         of an {@link IOException} of the clone after the fetch, {@code CorruptObjectException} for a malformed
     *         fetched commit or tree the hold did not read, for an object too large to load, or for a kept checkpoint
     *         reference that stands on such a commit; a refusal of the
     *         provider or a failed push is reported through the pending subjects, not as a non-success. An exception
     *         of the provider propagates unchanged, after the updates of the fetch were emitted; an exception an
     *         observer throws during that emission is added to it as suppressed
     */
    StoreResult<StoreWriter.Anchoring> dueCheck(BooleanSupplier closed) {
        Objects.requireNonNull(closed, "closed");
        RepositoryGuard guard = clone.guard();
        if (guard.insideCallback()) {
            // the same rule as the refused close(): a callback never waits for the anchoring lock, and no observer is
            // called from a thread that holds a lock of the clone
            return StoreResult.of(StoreOutcome.REFUSED, ANCHOR_IN_CALLBACK);
        }
        AnchorProvider active = provider;
        AnchorNotes proofs = notes;
        List<StoreEvents.Update> updates = new ArrayList<>();
        // the updates the fetch collected reach the index and the listeners however a due check that ran ended, an
        // exception of an observer suppressed into one of the provider; a due check refused for a closed clone reaches
        // no observer, which would read the released repository
        try (var emission = events.emission(updates)) {
            return guard.anchoring(() -> {
                if (closed.getAsBoolean()) {
                    // skipped under the anchoring lock that reads the closed flag, so the decision follows that read
                    emission.skip();
                    return StoreResult.of(StoreOutcome.REFUSED, CLOSED);
                }
                if (active == null || proofs == null) {
                    return StoreResult.ok(new StoreWriter.Anchoring(List.of(), List.of()));
                }
                return run(active, proofs, guard, updates);
            });
        }
    }

    private StoreResult<StoreWriter.Anchoring> run(AnchorProvider active, AnchorNotes proofs, RepositoryGuard guard,
            List<StoreEvents.Update> updates) {
        List<String> anchored = new ArrayList<>();
        StoreResult<Plan> planned = guard.shared(() -> guard.transport(() -> prepare(proofs, anchored, updates)));
        if (!planned.isOk()) {
            if (!String.valueOf(planned.detail()).endsWith(KEPT_NOT_PUSHED)) {
                // a failed push of a kept proof was logged once already, by the notes (GIT_STORE-112)
                LOGGER.warn(GitStoreLogMessages.WARN.ANCHORING_PENDING, clone.alias(),
                        StoreResult.name(planned.outcome()));
            }
            return new StoreResult<>(planned.outcome(), null, planned.detail());
        }
        Plan plan = Objects.requireNonNull(planned.value());
        AnchorNotes.Tip tip = plan.tip();
        List<Subject> pending = plan.pending();
        int index = 0;
        @Nullable String reason = null;
        while (index < pending.size() && reason == null) {
            Subject subject = pending.get(index);
            Step step = anchor(active, proofs, guard, subject, tip);
            AnchorNotes.@Nullable Tip next = step.tip();
            if (next == null) {
                reason = step.reason();
            } else {
                tip = next;
                anchored.add(subject.id().name());
                index++;
            }
        }
        @Nullable String notMade = plan.checkpointNotMade();
        if (notMade != null) {
            // told once the proofs of the pending subjects were asked for: a checkpoint that is not made stops no
            // version, and a subject that got no proof all the same is named with its reason
            return StoreResult.of(StoreOutcome.INCOMPLETE, reason == null ? notMade : notMade + SUBJECT_PENDING + reason);
        }
        List<String> left = pending.subList(index, pending.size()).stream().map(subject -> subject.id().name())
                .toList();
        return StoreResult.ok(new StoreWriter.Anchoring(anchored, left, reason));
    }

    /**
     * How the anchoring of one subject ended.
     *
     * @param tip    the tip the next proof extends, the new notes commit with this proof; {@code null} when the
     *               provider failed, the publication failed or the tip moved, which ends the due check with the
     *               subject pending
     * @param reason why the subject is left pending; {@code null} with a tip
     */
    private record Step(AnchorNotes.@Nullable Tip tip, @Nullable String reason) {
    }

    /**
     * The reason of a non-success for the caller and the log: the outcome and, after a colon, the detail.
     *
     * @param outcome the outcome
     * @param detail  a detail the store may pass on
     */
    private static String reason(StoreResult.Outcome outcome, @Nullable String detail) {
        return StoreResult.name(outcome) + ": " + detail;
    }

    /**
     * Phases two and three for one subject: obtains its proof with the proof of the tip as {@code previous}, then
     * publishes it onto that tip.
     *
     * @return the tip the next proof extends, or the reason the subject is left pending: the provider failed, the
     *         publication failed or the tip moved, which ends the due check
     */
    private Step anchor(AnchorProvider active, AnchorNotes proofs, RepositoryGuard guard, Subject subject,
            AnchorNotes.Tip tip) {
        var obtained = obtain(active, subject, tip.proof());
        if (!obtained.isOk()) {
            String reason = reason(obtained.outcome(), obtained.detail());
            LOGGER.warn(GitStoreLogMessages.WARN.ANCHORING_PENDING, clone.alias(), reason);
            return new Step(null, reason);
        }
        var proof = new AnchorNotes.Kept(tip.commit(), Objects.requireNonNull(obtained.value()));
        var published = guard.shared(() -> guard.transport(() -> publish(proofs, subject, proof)));
        if (!published.isOk()) {
            // the details of an incomplete publication are the store's own and name a reference or a class; another
            // outcome is the signing key source's or Git's, whose detail is not passed on
            String reason = published.outcome() == StoreOutcome.INCOMPLETE
                    ? reason(published.outcome(), published.detail())
                    : StoreResult.name(published.outcome());
            if (!AnchorNotes.pushFailed(published)) {
                // a failed push was logged once already, by the notes (GIT_STORE-112)
                LOGGER.warn(GitStoreLogMessages.WARN.ANCHORING_PENDING, clone.alias(), reason);
            }
            return new Step(null, reason);
        }
        LOGGER.info(GitStoreLogMessages.INFO.SUBJECT_ANCHORED, clone.alias(), subject.id().name());
        return new Step(new AnchorNotes.Tip(published.value(), proof.proof()), null);
    }

    /**
     * Asks the provider for one proof. A refusal of the provider, or an empty or oversized proof, leaves the subject
     * pending; an exception of the provider is not caught and propagates to the caller of the due check.
     *
     * @return the proof, or a non-success whose detail may be passed on: the detail of the provider when it declares
     *         it ({@link AnchorProvider#refusalDetails()}), {@value #NO_REASON} in its place otherwise
     */
    private StoreResult<byte[]> obtain(AnchorProvider active, Subject subject, byte[] previous) {
        var obtained = active.obtain(clone.alias(), subject.id(), subject.time(), previous.clone());
        if (!obtained.isOk()) {
            // the detail of a provider is not trusted with a secret: only a text it declares is passed on
            @Nullable String detail = obtained.detail();
            boolean declared = detail != null && active.refusalDetails().contains(detail);
            return new StoreResult<>(obtained.outcome(), null, declared ? detail : NO_REASON);
        }
        byte[] proof = obtained.value();
        if (proof == null || proof.length == 0) {
            // an empty proof proves nothing and would read as the start of a chain to the next proof
            return StoreResult.of(StoreOutcome.REFUSED, "anchor: provider returned no proof");
        }
        if (proof.length > PROOF_LIMIT) {
            // a note above the read bound of every note would block the anchoring and its verification for good
            return StoreResult.of(StoreOutcome.REFUSED, PROOF_TOO_LARGE);
        }
        return obtained;
    }

    /**
     * Phase one, under the transport lock: fetch, push what an earlier due check kept, make a due checkpoint, and
     * derive the pending subjects with the notes tip.
     * <p>
     * Every read of the clone after the fetch, of a commit, a notes or checkpoint tree or a blob, goes through
     * {@link RepositoryReader} of {@code git-core}, which converts JGit 8.0.0's unchecked parse failures and its
     * {@code LargeObjectException} for an object too large to load into a {@code CorruptObjectException}, an
     * {@link IOException} this method ends as {@link StoreOutcome#INCOMPLETE} naming its class; the engine keeps no
     * conversion of its own. The reference updates of the checkpoints that can stand on such a commit, the deletion and
     * the forced update of a kept checkpoint reference, run through that reader too
     * ({@link RepositoryReader#update(org.eclipse.jgit.lib.Repository, org.eclipse.jgit.lib.RefUpdate)}), because JGit
     * 8.0.0 {@code RefUpdate} parses the object a reference stands on even for a forced update or a deletion: a
     * forced update of a kept reference at a commit JGit cannot load or parse thus ends the due check as
     * {@code INCOMPLETE} naming {@code CorruptObjectException}, and the forced deletion of a stale one deletes it.
     * A commit the hold of the fetch reads first ends the due
     * check with the non-success of the hold. The due check then ends with a result and the updates its fetch collected are still emitted. Every other
     * exception propagates.
     */
    private StoreResult<Plan> prepare(AnchorNotes proofs, List<String> anchored, List<StoreEvents.Update> updates) {
        // the versions stand on main: the fault of another branch does not end the due check
        var fetched = hold.fetchFor(updates, StoreReferences.MAIN);
        if (!fetched.isOk()) {
            return new StoreResult<>(fetched.outcome(), null, fetched.detail());
        }
        try {
            Checkpointed checkpointed = checkpoint();
            Checkpoints.Standing standing = checkpointed.standing();
            if (standing == Checkpoints.Standing.STRANDED) {
                return StoreResult.of(StoreOutcome.INCOMPLETE, "anchor: a checkpoint tag that was not pushed remains");
            }
            if (standing == Checkpoints.Standing.UNTARGETED) {
                return StoreResult.of(StoreOutcome.INCOMPLETE, "anchor: the newest checkpoint tag points at no commit");
            }
            Map<ObjectId, Instant> subjects = subjects();
            Set<ObjectId> held = proofs.annotated();
            if (held.size() >= GitNotes.MAX_NOTES && !held.containsAll(subjects.keySet())) {
                // the write of one more note would be refused (GitNotes.write): no proof is asked for or kept, and
                // a kept one is only dropped
                dropStale(proofs, subjects, held);
                return StoreResult.of(StoreOutcome.REFUSED, proofs.notesRef() + NOTES_FULL);
            }
            Optional<StoreResult<ObjectId>> failed = pushKept(proofs, subjects, held, anchored);
            if (failed.isPresent()) {
                // only a failed push was logged already (GIT_STORE-112); every other failure is logged by run()
                String reason = AnchorNotes.pushFailed(failed.get()) ? KEPT_NOT_PUSHED : KEPT_NOT_PUBLISHED;
                return StoreResult.of(StoreOutcome.INCOMPLETE, proofs.notesRef() + reason);
            }
            Set<ObjectId> annotated = proofs.annotated();
            List<Subject> pending = new ArrayList<>();
            for (Map.Entry<ObjectId, Instant> subject : subjects.entrySet()) {
                if (!annotated.contains(subject.getKey())) {
                    pending.add(new Subject(subject.getKey(), subject.getValue()));
                }
            }
            pending.sort(Comparator.comparing(Subject::time).thenComparing(subject -> subject.id().name()));
            Optional<AnchorNotes.Tip> tip = proofs.current();
            if (tip.isEmpty()) {
                return StoreResult.of(StoreOutcome.INCOMPLETE,
                        proofs.notesRef() + ": no proof predecessor is identified on the notes tip");
            }
            return StoreResult.ok(new Plan(pending, tip.get(), checkpointed.notMade()));
        } catch (IOException e) {
            String type = e.getClass().getSimpleName();
            LOGGER.debug("I/O failure of the due check: %s", type);
            return StoreResult.of(StoreOutcome.INCOMPLETE, DETAIL + type);
        }
    }

    /**
     * Repairs the checkpoints an earlier due check kept, then makes a due checkpoint unless a kept one still waits for
     * its tag push. A newest checkpoint tag that points at no commit blocks both: nothing is repaired or made, since
     * only the first checkpoint has no parent.
     *
     * @return how the checkpoints stand, with the detail of a due checkpoint that was not made and that the due check
     *         ends with
     */
    private Checkpointed checkpoint() throws IOException {
        Checkpoints.Latest latest = checkpoints.latest();
        if (latest.untargeted()) {
            LOGGER.debug("The newest checkpoint tag points at no commit; no checkpoint is made");
            return new Checkpointed(Checkpoints.Standing.UNTARGETED, null);
        }
        Checkpoints.Repair repair = checkpoints.repair(latest);
        if (repair.standing() != Checkpoints.Standing.CURRENT) {
            return told(repair.standing());
        }
        if (!repair.pushed().isEmpty()) {
            latest = checkpoints.latest();
        }
        if (hold.anyHeld() || hold.anyFault()) {
            // a checkpoint lists the branches of the clone, and a held branch or one that could not be checked does
            // not stand for the remote (GDR-STORE-26); the versions are still anchored
            LOGGER.debug("A branch is held or could not be checked; no checkpoint is made");
            return new Checkpointed(Checkpoints.Standing.CURRENT, null);
        }
        byte[] listed = Checkpoints.refsFile(clone.repository());
        if (!checkpoints.due(latest, listed, committing.clock().instant(), configuration.checkpointInterval())) {
            return new Checkpointed(Checkpoints.Standing.CURRENT, null);
        }
        if (latest.number() >= StoreReferences.MAX_VERSION_NUMBER) {
            LOGGER.warn(GitStoreLogMessages.WARN.CHECKPOINT_NOT_MADE, clone.alias(), CHECKPOINTS_FULL);
            return new Checkpointed(Checkpoints.Standing.CURRENT, CHECKPOINTS_FULL);
        }
        if (listed.length > ExplicitSave.BLOB_LIMIT) {
            // the list is measured before it is written: every later due check and the verification read it bounded
            // by that limit, so a larger one would stop the anchoring for good; the versions are still anchored
            LOGGER.warn(GitStoreLogMessages.WARN.CHECKPOINT_NOT_MADE, clone.alias(), LIST_TOO_LARGE);
            return new Checkpointed(Checkpoints.Standing.CURRENT, null);
        }
        var created = checkpoints.create(latest, listed);
        Checkpoints.@Nullable Standing standing = created.value();
        if (created.isOk() && standing != null) {
            return told(standing);
        }
        // the detail of a commit that was not kept is the store's own; every other one is the signing key source's
        // or Git's and is not passed on
        String detail = created.outcome() == StoreOutcome.INCOMPLETE ? DETAIL + created.detail()
                : CHECKPOINT_NOT_WRITTEN + StoreResult.name(created.outcome());
        LOGGER.warn(GitStoreLogMessages.WARN.CHECKPOINT_NOT_MADE, clone.alias(), detail);
        return new Checkpointed(Checkpoints.Standing.CURRENT, detail);
    }

    /** The standing of the checkpoints, with the detail and the log record of a local tag that was not written. */
    private Checkpointed told(Checkpoints.Standing standing) {
        if (standing != Checkpoints.Standing.UNTAGGED) {
            return new Checkpointed(standing, null);
        }
        LOGGER.warn(GitStoreLogMessages.WARN.CHECKPOINT_NOT_MADE, clone.alias(), CHECKPOINT_UNTAGGED);
        return new Checkpointed(standing, CHECKPOINT_UNTAGGED);
    }

    /**
     * How the checkpoints stand after phase one.
     *
     * @param standing how they stand
     * @param notMade  the detail of a due checkpoint that was not made and that ends the due check once the pending
     *                 subjects were asked for; {@code null} otherwise
     */
    private record Checkpointed(Checkpoints.Standing standing, @Nullable String notMade) {
    }

    /**
     * Pushes the note of every proof an earlier due check kept, oldest subject first, and drops a kept proof whose
     * subject is no subject of the anchoring any more, got a note from the remote meanwhile, or extends another tip than
     * the current one, so a new proof is requested for it.
     *
     * @return the first publication of a kept proof that failed, so the caller tells a failed push, which
     *         {@link AnchorNotes#publish} logged already, from a failure before the push; empty when every kept proof
     *         that is still valid was pushed
     */
    private Optional<StoreResult<ObjectId>> pushKept(AnchorNotes proofs, Map<ObjectId, Instant> subjects,
            Set<ObjectId> annotated, List<String> anchored) throws IOException {
        Map<ObjectId, AnchorNotes.Kept> kept = dropStale(proofs, subjects, annotated);
        List<ObjectId> order = new ArrayList<>(kept.keySet());
        order.sort(Comparator.comparing((ObjectId id) -> subjects.getOrDefault(id, Instant.MIN))
                .thenComparing(ObjectId::name));
        for (ObjectId subject : order) {
            AnchorNotes.Kept proof = Objects.requireNonNull(kept.get(subject));
            var published = proofs.publish(subject, proof);
            if (!published.isOk()) {
                return Optional.of(published);
            }
            anchored.add(subject.name());
            LOGGER.info(GitStoreLogMessages.INFO.SUBJECT_ANCHORED, clone.alias(), subject.name());
        }
        return Optional.empty();
    }

    /**
     * Drops every kept proof whose subject is no subject of the anchoring any more, got a note from the remote
     * meanwhile, or extends another tip than the current one.
     *
     * @return the kept proofs that stay, by subject
     */
    private static Map<ObjectId, AnchorNotes.Kept> dropStale(AnchorNotes proofs, Map<ObjectId, Instant> subjects,
            Set<ObjectId> annotated) throws IOException {
        Map<ObjectId, AnchorNotes.Kept> kept = new LinkedHashMap<>(proofs.kept());
        var entries = kept.entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            ObjectId subject = entry.getKey();
            if (!subjects.containsKey(subject) || annotated.contains(subject)
                    || !Objects.equals(entry.getValue().basis(), proofs.tip())) {
                proofs.drop(subject);
                entries.remove();
            }
        }
        return kept;
    }

    /**
     * Phase three, under the transport lock: keeps the proof, then writes its note onto the tip it extends and pushes
     * it.
     *
     * @return {@link StoreOutcome#OK} with the new notes commit; otherwise the non-success of the publication, for
     *         example {@link StoreOutcome#INCOMPLETE} for a tip that moved since phase one or a failed push
     */
    private StoreResult<ObjectId> publish(AnchorNotes proofs, Subject subject, AnchorNotes.Kept proof) {
        try {
            return proofs.publish(subject.id(), proof);
        } catch (IOException e) {
            String type = e.getClass().getSimpleName();
            LOGGER.debug("I/O failure of the publication of a proof: %s", type);
            return StoreResult.of(StoreOutcome.INCOMPLETE, DETAIL + type);
        }
    }

    /**
     * The subjects of the anchoring with their commit time: the commit of every version ({@link VersionTags}) unless
     * {@code anchor.versions} is {@code false}, and every checkpoint. A Git tag of the name form of a version that is
     * none is no subject, and neither is a checkpoint tag that points at no commit. The versions are read on the
     * chain of {@code main} and on that of the fetched {@code main} ({@link VersionTags#anchored}): while
     * {@code main} is held the store's own one is behind, and a version above it is anchored all the same
     * (GDR-STORE-26).
     */
    private Map<ObjectId, Instant> subjects() throws IOException {
        Map<ObjectId, Instant> subjects = new LinkedHashMap<>();
        Repository repository = clone.repository();
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            List<ObjectId> targets = new ArrayList<>();
            if (configuration.versions()) {
                VersionTags.anchored(repository).versions().forEach(version -> targets.add(version.commit()));
            }
            for (Ref ref : RepositoryReader.references(repository, StoreReferences.CHECKPOINTS)) {
                @Nullable ObjectId target = ref.getObjectId();
                if (StoreReferences.checkpointNumber(ref.getName()).isPresent() && target != null) {
                    targets.add(target);
                }
            }
            for (ObjectId target : targets) {
                Optional<RevCommit> commit = commit(walk, target);
                if (commit.isPresent()) {
                    subjects.put(commit.get().copy(), RepositoryReader.committer(commit.get()).getWhenAsInstant());
                }
            }
        }
        return subjects;
    }

    /**
     * The commit a Git tag points at, an annotated tag peeled; empty for a tag on a blob or a tree.
     *
     * @throws org.eclipse.jgit.errors.CorruptObjectException for a commit JGit cannot parse ({@link RepositoryReader})
     */
    private static Optional<RevCommit> commit(RevWalk walk, ObjectId target) throws IOException {
        try {
            return Optional.of(RepositoryReader.parseCommit(walk, target));
        } catch (IncorrectObjectTypeException _) {
            return Optional.empty();
        }
    }

    /**
     * A subject of the anchoring.
     *
     * @param id   the anchored commit
     * @param time its commit time
     */
    private record Subject(ObjectId id, Instant time) {
    }

    /**
     * What phase one derived.
     *
     * @param pending           the pending subjects, oldest first
     * @param tip               the notes tip the first proof extends, with the newest proof
     * @param checkpointNotMade the detail of a due checkpoint that was not made; {@code null} otherwise
     */
    private record Plan(List<Subject> pending, AnchorNotes.Tip tip, @Nullable String checkpointNotMade) {
    }
}
