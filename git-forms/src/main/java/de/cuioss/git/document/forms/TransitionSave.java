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

import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.CloneReader.ReadFailure;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.SaveReceipt;
import de.cuioss.git.document.store.SaveResult;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.git.document.store.Version;
import de.cuioss.tools.logging.CuiLogger;
import org.jspecify.annotations.Nullable;

/**
 * The mechanism of a transition of {@link DocumentTransitions} that may run: {@code intermediate-save}
 * writes the caller's edits as a draft; {@code save} and {@code finalize} write the draft of a caller who staged
 * something through {@link DraftStaging}, save it with a {@link TransitionStep}, which writes the status of the
 * document ({@link DocumentStatus}) on every attempt, and save the transition of a caller who staged nothing, and
 * of a save that ran no step, from the step alone through {@link UnchangedSave}, and for {@code finalize} finalize the
 * saved commit into a version; a resumed {@code finalize}
 * checks the saved state of the tip as a finalize does and only finalizes it ({@link #resumeFinalize}). A stage
 * operation, {@code complete} or {@code reopen} (GDR-FORMS-5), is the self-loop of the current state on {@code save}
 * and takes the save path: the draft with the part of its stage, the step with its stage checks and the
 * verification of an unchanged save; it is never finalized, and when its save saves nothing the author's draft is restored, best effort, to what it
 * held before the call, except at a path a later draft write of the author changed ({@link DraftStaging#restore}). A
 * step or a save that throws is restored the same way before the exception leaves, unless the save applied the draft
 * the call wrote, as when a listener or an index contributor throws after the push
 * ({@link DraftStaging#restoreUnapplied}); a listener or an index contributor also runs on the fetch moves of a save
 * that pushed nothing, and a draft such a save did not apply is restored when one of them throws there. An exception
 * of the restore is added to the propagating one as suppressed, never in its place.
 * Every save and finalize passes the store the attestation of {@link TransitionCall#commitAttestation()}, marked as
 * verified when the transition was verified.
 */
final class TransitionSave {

    private static final CuiLogger LOGGER = new CuiLogger(DocumentTransitions.class);

    /** The end of the detail of a resumed finalize whose tip holds another output than the library's. */
    private static final String FOREIGN_OUTPUT = ": not the generated output";

    /** The finalizes one transition makes: one that may complete an earlier finalize only, and one of its own. */
    private static final int FINALIZES = 2;

    private final StoreWriter writer;
    private final TransitionContext context;
    private final DraftStaging staging;
    private final UnchangedSave unchanged;

    /**
     * Creates the mechanisms of a kind.
     *
     * @param writer  the write path of the repository of the kind
     * @param context the kind and the reader of the writer's bare clone
     */
    TransitionSave(StoreWriter writer, TransitionContext context) {
        this.writer = writer;
        this.context = context;
        this.staging = new DraftStaging(writer, context);
        this.unchanged = new UnchangedSave(writer, context);
    }

    /**
     * Runs the mechanism of a transition.
     *
     * @param call    the transition, which may run
     * @param receipt the receipt of the call: the save and the finalize record what they wrote there, the step the key
     *                of an allocated running number; an {@code intermediate-save} records nothing
     * @return the result of the transition
     */
    Result perform(TransitionCall call, SaveReceipt receipt) {
        if (call.transition().mechanism() == Mechanism.INTERMEDIATE_SAVE) {
            StoreResult<String> drafted = writer.draft(call.caller(), call.key(), call.change().edits(),
                    call.change().message());
            return drafted.isOk() ? new Result.Performed(Objects.requireNonNull(drafted.value()), call.key(), null)
                    : TransitionOutcomes.passOn(drafted);
        }
        return save(call, receipt, false);
    }

    /**
     * The save of a transition on {@code save} or {@code finalize}: the base of the merge, the check that the
     * repository allocates the number of a new entry ({@link TransitionContext#noAllocation}), the draft with the
     * state, the save with the step, the verification of an unchanged save, and for {@code finalize} the finalize
     * after it.
     * The save, the second save of an unchanged save whose output is stale ({@link UnchangedSave#verifySaved}) and the
     * finalize record what they wrote before their events are emitted: the save in the receipt of the transition, the
     * other two in receipts of their own, which {@link #takeOver} carries over.
     */
    private Result save(TransitionCall call, SaveReceipt receipt, boolean overtaken) {
        StoreResult<String> draftRef = StoreReferences.draft(call.pseudonym(), call.key());
        if (!draftRef.isOk()) {
            return TransitionOutcomes.passOn(draftRef);
        }
        String draft = Objects.requireNonNull(draftRef.value());
        // read here only to end the call before its draft is written; the step reads the base of each attempt
        FormsResult<Map<String, @Nullable Object>> base;
        try {
            base = staging.base(draft, call.key(), call.documentPath());
        } catch (ReadFailure e) {
            return TransitionOutcomes.readFailed(e);
        }
        if (!base.isOk()) {
            return TransitionOutcomes.notPerformed(base);
        }
        // a new entry its repository allocates no number for ends here too (GDR-FORMS-24); the step asks every attempt
        @Nullable Result unallocated = notAllocated(call.key(), draft);
        if (unallocated != null) {
            return unallocated;
        }
        boolean staged;
        try {
            staged = stages(call, draft);
        } catch (ReadFailure e) {
            return TransitionOutcomes.readFailed(e);
        }
        if (!staged) {
            var watch = new UnchangedSave.DraftWatch(() -> context.reader().exists(draft));
            Result fromTip = fromTip(call, receipt, watch);
            // a draft written during the call is saved as one that was there from the start; one that is gone again
            // by then ends the call with the refusal of the attempt that met it
            return watch.arrived() && !overtaken ? save(call, receipt, true) : fromTip;
        }
        DraftStaging.Drafted drafted = staging.draftOf(call, draft);
        @Nullable Result ended = drafted.ended();
        if (ended != null) {
            return ended;
        }
        @Nullable Result refused = drafted.refused();
        if (refused != null) {
            return notSaved(call, drafted, refused);
        }
        TransitionStep step;
        var expected = new ExpectedDocument(call);
        SaveResult saved;
        try (var restoreGuard = new DraftRestoreGuard(call, drafted)) {
            step = context.step(call, () -> staging.base(draft, call.key(), call.documentPath()));
            step.recordAllocationsIn(receipt, call.key());
            saved = saveWith(call, expected.comparing(step), step, receipt);
            restoreGuard.returned();
        } finally {
            keepKeyOfPushedSave(receipt, call.key());
        }
        return switch (saved) {
            case SaveResult.Saved(String commitId) -> afterSave(call, step, commitId, receipt);
            case SaveResult.Conflicting(List<String> paths) -> notSaved(call, drafted, new Result.Conflicting(paths));
            case SaveResult.NotSaved notSaved -> {
                @Nullable Result conflict = expected.conflict();
                yield notSaved(call, drafted,
                        conflict == null ? TransitionOutcomes.refused(step, notSaved) : conflict);
            }
        };
    }

    /**
     * Saves with the step as the save compares it ({@link ExpectedDocument#comparing}), and gives the receipt the commit of the former save when the save repeated the first save
     * of a new entry and wrote nothing ({@link TransitionStep#published}), whether the save returned or threw: the
     * store records the tip of the branch for a save without a commit, before its events are emitted, and that tip
     * may be the commit of somebody else. A {@code finalize} keeps the tip, which it finalizes.
     */
    private SaveResult saveWith(TransitionCall call, SaveStep compared, TransitionStep step, SaveReceipt receipt) {
        try {
            return writer.save(call.caller(), call.commitAttestation(), call.key(),
                    call.change().expectedBlobIds(), call.change().message(), compared, receipt);
        } finally {
            Optional<String> recorded = receipt.commitId();
            Optional<String> former = step.published();
            if (recorded.isPresent() && former.isPresent() && !step.wrote(recorded.get())
                    && call.transition().mechanism() != Mechanism.FINALIZE) {
                receipt.recordCommit(former.get());
            }
        }
    }

    /**
     * Whether a call goes through a draft: it brings edits, it is a stage operation, whose part is staged, the caller
     * has a draft, or the target branch does not hold the file of the document or entry yet, which the draft then
     * creates. Every other call stages nothing, and its transition is saved from the step alone ({@link #fromTip}).
     *
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    private boolean stages(TransitionCall call, String draft) {
        if (!call.change().edits().isEmpty() || call.stageOperation() != null || context.reader().exists(draft)) {
            return true;
        }
        String target = StoreReferences.target(call.key());
        return !context.reader().exists(target) || context.reader().read(target, call.documentPath()).isEmpty();
    }

    /**
     * The transition of a caller who staged nothing: its status is written from the step alone
     * ({@link UnchangedSave#fromStep}), a save that fetches and applies the step to the tip of every attempt, as the
     * save of a draft does, and that returns the tip when the tip holds what the step writes. The transition is then
     * finalized for {@code finalize}. No draft is written, and none is read or settled.
     */
    private Result fromTip(TransitionCall call, SaveReceipt receipt, UnchangedSave.DraftWatch watch) {
        receipt.clear();
        receipt.recordKey(call.key());
        Result saved = unchanged.fromStep(call, receipt, watch);
        Result result = saved instanceof Result.Performed written
                && call.transition().mechanism() == Mechanism.FINALIZE
                ? finalizeVersion(call, call.key(), new Pin(written.commitId(), written.commitId()), null, receipt)
                : saved;
        // a call that wrote nothing because the tip holds what it would write is performed at that tip
        if (result instanceof Result.Performed performed && receipt.commitId().isEmpty()) {
            receipt.recordCommit(performed.commitId());
        }
        return result;
    }

    /**
     * Refuses a new entry its repository allocates no number for (GDR-FORMS-24) before anything is written. A clone
     * without the counter file of the repository may predate the first entry another instance saved there, which
     * needs no earlier counter any more, so such a refusal, one for an exception of the earlier counter included, is
     * decided once more after a fetch, and a fetch that fails is the result; the step of the save asks again on every
     * attempt. A draft a former save applied without settling it may be the repeat of a first call whose entry
     * exists (GDR-FORMS-9): it needs no number, so a refusal is not returned for it, and the step allocates, or
     * refuses the allocation, on the attempt that finds no entry. The clone holds the commit of such a save only
     * after a fetch, since a push without an answer leaves the fetched branch as it was; so a refusal for a new
     * entry that has a draft is decided after a fetch as well.
     *
     * @param key   the key of the call
     * @param draft the full name of the draft reference
     * @return the result of a call that is not performed, or {@code null} for a repository that allocates the number
     *         and for a key that is given none
     */
    private @Nullable Result notAllocated(DocumentKey key, String draft) {
        @Nullable Result refused = refusedAllocation(key);
        if (refused == null) {
            return null;
        }
        try {
            if (context.appliedBefore(key, draft)) {
                return null;
            }
            if (!context.draftedEntry(key, draft) && !context.needsEarlierCounter(key)) {
                return refused;
            }
        } catch (ReadFailure e) {
            return TransitionOutcomes.readFailed(e);
        }
        StoreResult<List<String>> fetched = writer.fetchFor(TransitionRunner.branchesOf(key));
        if (!fetched.isOk()) {
            return TransitionOutcomes.passOn(fetched);
        }
        try {
            return context.appliedBefore(key, draft) ? null : refusedAllocation(key);
        } catch (ReadFailure e) {
            return TransitionOutcomes.readFailed(e);
        }
    }

    /**
     * Refuses a new entry its repository allocates no number for, on the clone as it is. An
     * {@link UncheckedIOException} of the {@link RunningNumbers.Earlier} is the passed-on
     * {@link de.cuioss.git.document.core.GitOutcome#FAILED}, as the store ends a save whose step throws one.
     */
    private @Nullable Result refusedAllocation(DocumentKey key) {
        try {
            return context.noAllocation(key)
                    .map(refusal -> TransitionOutcomes.notPerformed(refusal.<String>result())).orElse(null);
        } catch (ReadFailure e) {
            return TransitionOutcomes.readFailed(e);
        } catch (UncheckedIOException e) {
            return TransitionOutcomes.stepFailed(key, e);
        }
    }

    /**
     * Puts the key of the call back into the receipt when the save recorded no commit, whether it returned or threw:
     * the store empties the receipt when the save starts and records a commit only for a save that ends
     * {@link SaveResult.Saved}, before its events are emitted, so a receipt without a commit belongs to a save that
     * pushed nothing, and the key of a running number its step allocated on an attempt names nothing this call wrote
     * (GDR-FORMS-9). The step records the key of an allocated number on an attempt whose edits it returns, and a save
     * that is {@link SaveResult.Saved} on such an attempt writes and pushes a commit, since its tree holds the new entry
     * file the tip lacks; so a receipt with a commit keeps the key of the number pushed. A repeat after a lost answer
     * records the key of the entry the former save created and can be {@link SaveResult.Saved} without a commit;
     * {@link #afterSave} then records that key again, with the commit of the former save. A receipt without a key, as
     * after a person directory that answered no pseudonym, stays without one.
     *
     * @param receipt the receipt of the call
     * @param callKey the key of the call: the ULID of the draft of a new entry
     */
    private static void keepKeyOfPushedSave(SaveReceipt receipt, DocumentKey callKey) {
        if (receipt.key().isPresent() && receipt.commitId().isEmpty()) {
            receipt.recordKey(callKey);
        }
    }

    /**
     * Carries what a later store call of the transition recorded in a receipt of its own over into the receipt of the
     * transition, whether the call returned or threw: its key, and its version with the version commit, else its
     * commit. What it did not record keeps the value of the earlier call, so a finalize that reached no version commit
     * leaves the commit of the save, and a second save that saved nothing leaves the commit the first one recorded.
     * The store empties a receipt when a call starts, so the call writes its own receipt, not the one of the
     * transition.
     *
     * @param transition the receipt of the transition
     * @param call       the receipt the store call recorded in
     */
    static void takeOver(SaveReceipt transition, SaveReceipt call) {
        call.key().ifPresent(transition::recordKey);
        Optional<Version> version = call.version();
        if (version.isPresent()) {
            transition.recordVersion(version.get());
        } else {
            call.commitId().ifPresent(transition::recordCommit);
        }
    }

    /**
     * Ends a transition that saved nothing: a stage operation (GDR-FORMS-5), and a transition whose draft write
     * overtook one of the author, restores the author's draft first ({@link DraftStaging#restore}), so what it staged
     * leaves no change behind. The restore is best effort: whatever it did, the result is the one passed in. A restore
     * that put nothing back because the clone could not be read, the draft write failed or an unacknowledged save
     * applied a draft the author wrote again since
     * ({@link DraftStaging.Restoration#FAILED}), or that put back only the paths no later draft write changed
     * ({@link DraftStaging.Restoration#PARTLY_RESTORED}), is logged as {@code GIT_FORMS-100} with the mechanism and the
     * name of the restoration only, under the logger of {@link DocumentTransitions}.
     */
    private Result notSaved(TransitionCall call, DraftStaging.Drafted drafted, Result result) {
        DraftStaging.Restoration restoration = staging.restore(call, drafted);
        if (restoration == DraftStaging.Restoration.FAILED
                || restoration == DraftStaging.Restoration.PARTLY_RESTORED) {
            LOGGER.warn(GitFormsLogMessages.WARN.RESTORE_INCOMPLETE, call.transition().mechanism().fileName(),
                    restoration.name());
        }
        return result;
    }

    /**
     * Restores the author's draft when the step or the save of a stage operation throws, unless the save applied the
     * draft the call wrote ({@link DraftStaging#restoreUnapplied}). A step, a signing key source or an attestation that
     * throws ends the save before anything is pushed, and the draft is restored as after a save that saved nothing
     * ({@link #notSaved}); a {@link de.cuioss.git.document.store.CommitListener} or an
     * {@link de.cuioss.git.document.store.IndexContributor} that throws does so after the remote accepted the push and
     * the store settled the draft, and a draft the save applied keeps what the call staged, as the pushed commit does;
     * it may also throw on the fetch moves of a save that pushed nothing, which applied no draft, so the draft is
     * restored as after a save that saved nothing. The Git state decides which case it is, not the exception, and the
     * exception propagates unchanged either way.
     * The restore runs in {@link #close()} of a try-with-resources statement, so an exception the restore itself
     * throws is added to the propagating exception as suppressed and never replaces it (JLS 21, 14.20.3.1), with no
     * catch of the propagating exception. A save that returned a result restores nothing here: its result decides.
     */
    private final class DraftRestoreGuard implements AutoCloseable {

        private final TransitionCall call;
        private final DraftStaging.Drafted drafted;
        private boolean returned;

        DraftRestoreGuard(TransitionCall call, DraftStaging.Drafted drafted) {
            this.call = call;
            this.drafted = drafted;
        }

        /** Marks that the save returned a result. */
        void returned() {
            returned = true;
        }

        @Override
        public void close() {
            if (!returned) {
                staging.restoreUnapplied(call, drafted);
            }
        }
    }

    /**
     * Continues after a save: a save that did not run the step was unchanged and is verified first, then the
     * transition is performed with the saved commit, finalized for {@code finalize}; when the verification rewrites a
     * stale output, its second save records its commit in the receipt, replacing the first. A save whose step
     * allocated a running number (GDR-FORMS-9) continues with the key of that number: the finalize finalizes the entry
     * under it, {@link Result.Performed#key()} reports it, and so does {@link Result.NotPerformed#allocatedKey()} of a
     * finalize that failed or created no version of the saved state, under which the caller performs the transition
     * again.
     * <p>
     * A save that repeats the first save of a new entry after a lost answer ({@link TransitionStep#published}) continues
     * with the key of the entry that save created, as one that allocated the number. When it wrote nothing, the
     * transition on {@code save} is performed with the commit of that former save, which recorded it; the tip may be
     * the commit of somebody else. A {@code finalize} finalizes the tip, which holds the entry.
     */
    private Result afterSave(TransitionCall call, TransitionStep step, String commitId, SaveReceipt receipt) {
        String saved = commitId;
        if (!step.ran()) {
            Result verified = unchanged.verifySaved(call, commitId, receipt);
            if (!(verified instanceof Result.Performed performed)) {
                return verified;
            }
            saved = performed.commitId();
        } else if (!step.wrote(commitId)) {
            Optional<String> published = step.published();
            // a repeat that wrote nothing: the commit of the former save is the caller's, the tip may be another's, and
            // the receipt holds that commit already
            if (published.isPresent() && call.transition().mechanism() != Mechanism.FINALIZE) {
                saved = published.get();
            }
        }
        @Nullable DocumentKey allocated = step.allocated()
                .map(number -> new DocumentKey(call.key().collection(), number)).orElse(null);
        if (allocated != null) {
            receipt.recordKey(allocated);
        }
        DocumentKey key = allocated == null ? call.key() : allocated;
        return call.transition().mechanism() == Mechanism.FINALIZE
                ? finalizeVersion(call, key, new Pin(saved, saved), allocated, receipt)
                : new Result.Performed(saved, key, null);
    }

    /**
     * The finalize-only path of a resumed transition on {@code finalize} (GDR-FORMS-5): the saved state on the tip of
     * the target branch is finalized into a version, pinned to that tip, without a second state write and without a
     * save. Before the finalize, the finalize-time checks of {@link TransitionStep#checkSaved} are applied to the data
     * of the tip, joined with its parts: a tip that a later save in the {@code to} state changed, such as a save of
     * {@code approved} to {@code approved} that removed a required field of a split part, is refused with the outcome
     * and the findings a finalize of that tip through a save would return, and nothing is written. A branch that moved
     * since the clone was read is refused by the pin of the store with nothing written.
     *
     * @param call        the resumed transition, which may run
     * @param tipCommitId the full id of the tip of the target branch, which holds the saved state
     * @param receipt     the receipt of the call, in which the finalize records what it wrote
     * @return the refusal of the checks, or the result of the finalize, see
     *         {@link #finalizeVersion(TransitionCall, DocumentKey, Pin, DocumentKey, SaveReceipt)}
     */
    Result resumeFinalize(TransitionCall call, String tipCommitId, SaveReceipt receipt) {
        // the version must hold the commit that entered the state; a later commit of the tip may have saved no content
        FormsResult<Optional<String>> entered;
        try {
            entered = context.enteredThrough(tipCommitId, call.documentPath(), call.transition());
        } catch (ReadFailure e) {
            return TransitionOutcomes.readFailed(e);
        }
        if (!entered.isOk()) {
            return TransitionOutcomes.notPerformed(entered);
        }
        var pin = new Pin(tipCommitId, Objects.requireNonNull(entered.value()).orElse(tipCommitId));
        @Nullable Result refused = checkResumed(call, pin);
        return refused == null ? finalizeVersion(call, call.key(), pin, null, receipt) : refused;
    }

    /**
     * Applies the finalize-time checks to the saved tip of a resumed finalize, outside a save of the store, with the
     * failures a save of the store maps: a {@link ReadFailure} of the clone reader, an I/O failure reading the saved
     * commit, and an {@link UncheckedIOException} of the checks, for example of a {@link CatalogResolver} for its own
     * I/O failure, end the transition as the passed-on {@link de.cuioss.git.document.core.GitOutcome#FAILED}; every
     * other exception of the checks propagates unchanged to the caller of the transition, with nothing written. A tip
     * whose generated output is not the library's ends it with {@link FormsOutcome#MISMATCH} ({@link #ownOutput}).
     *
     * @return {@code null} when the tip passes the checks; otherwise the result that ends the transition
     */
    private @Nullable Result checkResumed(TransitionCall call, Pin pin) {
        TransitionStep check = context.step(call, () -> FormsResult.ok(Map.of()));
        try {
            if (check.checkSaved(context.reader().savedCommit(pin.commitId()))
                    instanceof SaveStep.Edits(List<GitTreeEdit> edits, _, _)) {
                String output = context.directory(call.key()) + "/" + DocumentLayout.OUTPUT_FILE;
                return ownOutput(call.key(), pin, edits, output) ? null
                        : new Result.NotPerformed(FormsOutcome.MISMATCH, output + FOREIGN_OUTPUT);
            }
        } catch (ReadFailure e) {
            return TransitionOutcomes.readFailed(e);
        } catch (UncheckedIOException e) {
            return TransitionOutcomes.stepFailed(call.key(), e);
        }
        return TransitionOutcomes.fromCapture(check);
    }

    /**
     * Whether the tip of a resumed finalize holds the generated output of the library. The output is no content, so a
     * change of it alone changes no revision, and a resumed finalize writes none: the output of the tip must be the one
     * generated from its data now, or, since the template may have changed meanwhile, that of the commit that entered
     * the state while the content is still the same.
     *
     * @param edits  the edits a save of the tip would write, the output of a kind that generates one among them
     * @param output the path of the output
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    private boolean ownOutput(DocumentKey key, Pin pin, List<GitTreeEdit> edits, String output) {
        Optional<GitTreeEdit> generated = edits.stream().filter(edit -> edit.path().equals(output)).findFirst();
        if (generated.isEmpty()) {
            return true;
        }
        Optional<GitTreeEdit.Put> held = context.reader().fileAt(pin.commitId(), output);
        if (held.equals(generated)) {
            return true;
        }
        var guards = context.guards();
        return held.equals(context.reader().fileAt(pin.entering(), output))
                && guards.revisionAt(key, pin.commitId()).equals(guards.revisionAt(key, pin.entering()));
    }

    /**
     * What a finalize is pinned to.
     *
     * @param commitId the full id of the commit the store finalizes
     * @param entering the full id of the commit that entered the finalized state, which the version must hold, and
     *                 with it the content of {@code commitId}
     */
    private record Pin(String commitId, String entering) {
    }

    /**
     * The finalize of a transition on {@code finalize}, pinned to the commit the transition saved, or that a resumed
     * transition found on the tip: a new version commit is written only from that commit, so the version holds exactly
     * the saved state. When an earlier version of the document is merged but its reference is missing, the store only
     * completes that version, whatever the pin says. So the version is read: it must hold the commit that entered the
     * state ({@link TransitionContext#versionHolds}) and be made from the content of the pinned commit
     * ({@link TransitionContext#finalizedCommit}, {@link TransitionGuards#revisionAt}), which a later save within the
     * state may have changed. When it is not, the earlier finalize is complete now and the document is finalized once
     * more, pinned to the same commit. A version that does not hold it then either leaves the transition {@link
     * FormsOutcome#SAVED_NOT_FINALIZED}. A failure leaves the saved state in place, and so does a branch that moved
     * after the save, which the store refuses with the passed-on outcome it returns; no compensating write is made. A
     * failed finalize, a finalize whose version cannot be read and a finalize that created no version of the saved
     * state carry the key of the running number the save of this call allocated, under which the caller performs the
     * transition again: the retry resumes the finalize and allocates no second number. A retry is refused when the
     * earlier finalize was completed here and only the later save within the state was not finalized: the finalize that
     * entered the state is complete then, and that content enters the next version, as every save after a completed
     * finalize does.
     *
     * @param pin       what the version is made from and must hold
     * @param allocated the key of the running number the save of this call allocated; {@code null} when it allocated
     *                  none, and for a resumed finalize
     * @param receipt   the receipt of the transition; the finalize records in a receipt of its own, before its events
     *                  are emitted, which {@link #takeOver} carries over, also when the finalize throws
     */
    private Result finalizeVersion(TransitionCall call, DocumentKey key, Pin pin, @Nullable DocumentKey allocated,
            SaveReceipt receipt) {
        for (int attempt = 0; attempt < FINALIZES; attempt++) {
            StoreResult<Version> finalized = finalizePinned(call, key, pin.commitId(), receipt);
            if (!finalized.isOk()) {
                return TransitionOutcomes.passOn(finalized, allocated);
            }
            Version version = Objects.requireNonNull(finalized.value());
            try {
                if (context.versionHolds(version.commitId(), key, pin.entering())
                        && context.guards().revisionAt(key, context.finalizedCommit(version.commitId()))
                        .equals(context.guards().revisionAt(key, pin.commitId()))) {
                    return new Result.Performed(version.commitId(), key, version);
                }
            } catch (ReadFailure e) {
                return TransitionOutcomes.readFailed(e, allocated);
            }
        }
        return TransitionOutcomes.savedNotFinalized(allocated);
    }

    /** One finalize of the store, whose receipt is carried over also when it throws. */
    private StoreResult<Version> finalizePinned(TransitionCall call, DocumentKey key, String commitId,
            SaveReceipt receipt) {
        var finalizeReceipt = new SaveReceipt();
        try {
            return writer.finalizeVersion(call.caller(), call.commitAttestation(), key, commitId, finalizeReceipt);
        } finally {
            takeOver(receipt, finalizeReceipt);
        }
    }
}
