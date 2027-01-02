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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.CloneReader.ReadFailure;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.store.SaveReceipt;
import de.cuioss.git.document.store.SaveResult;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import org.jspecify.annotations.Nullable;

/**
 * The verification of a save of {@link DocumentTransitions} that ran no step, because its draft changed nothing, and
 * of a transition whose caller staged nothing: the checks of the step applied to the saved commit, and the write of
 * what is stale on that commit, the status of the document and its output, through a save from the step alone
 * ({@link StoreWriter#saveFromStep}), which needs no draft and leaves a draft of the caller as it is.
 */
final class UnchangedSave {

    private final StoreWriter writer;
    private final TransitionContext context;

    /**
     * Creates the verification of the unchanged saves of a kind.
     *
     * @param writer  the write path of the repository of the kind
     * @param context the kind and the reader of the writer's bare clone
     */
    UnchangedSave(StoreWriter writer, TransitionContext context) {
        this.writer = writer;
        this.context = context;
    }

    /**
     * Verifies the commit of a save that did not run the step, because its draft changed nothing (a self-loop such as
     * {@code approved} to {@code approved} writes identical content): the checks of the step are applied to the saved
     * commit through the view {@link CloneReader#savedCommit(String)}. A refusal ends the transition as the refusal of
     * a step would, before anything is finalized or written. When the step's edits equal the files of the saved commit,
     * the commit stands, and a transition a {@code distinct-from} lists is refused, since no commit names its performer
     * ({@link TransitionGuards#mustBeRecorded}); otherwise the status or the output is stale, and the edits are written
     * through a save from a fresh step alone, whose commit the transition continues with. When another call
     * regenerated the output meanwhile, that second save changes nothing either, whether or not it runs the step, and
     * the commit it returns is the one of the other call. The checks run outside a save of the store, with the failures a
     * save of the store maps: a {@link ReadFailure} of the clone reader, an I/O failure reading the saved commit, and an
     * {@link UncheckedIOException} of the checks, for example of a {@link CatalogResolver} for its own I/O failure, end
     * the transition as the passed-on {@link de.cuioss.git.document.core.GitOutcome#FAILED}, the detail of the latter
     * naming the class of the exception only; every other exception of the checks propagates unchanged to the caller of
     * the transition, the saved commit staying on the branch and nothing being finalized. The second save records its
     * commit in a receipt of its own before its events are emitted, which {@link TransitionSave#takeOver} carries over
     * into the receipt of the call whether the save returned or threw, so the receipt holds the rewrite's commit also
     * when a listener or an index contributor throws after its push, and the commit the first save recorded when the
     * second save saved nothing.
     *
     * @param call     the transition
     * @param commitId the full id of the saved commit
     * @param receipt  the receipt of the call, into which what the second save recorded is carried over
     * @return {@link Result.Performed} with the commit the transition continues with, or the result that ends it
     */
    Result verifySaved(TransitionCall call, String commitId, SaveReceipt receipt) {
        SaveStep.Attempt view = context.reader().savedCommit(commitId);
        var check = context.step(call, () -> FormsResult.ok(Map.of()));
        SaveStep.Outcome outcome;
        List<GitTreeEdit> stale = List.of();
        try {
            // the tip and the produced tree are both the saved commit, so the merge takes its file whatever the base
            outcome = check.check(view);
            // the step of a kind supplies no binaries, so its edits are all it adds
            if (outcome instanceof SaveStep.Edits saved) {
                stale = stale(view, saved.edits());
            }
        } catch (ReadFailure e) {
            return TransitionOutcomes.readFailed(e);
        } catch (UncheckedIOException e) {
            return TransitionOutcomes.stepFailed(call.key(), e);
        }
        if (!(outcome instanceof SaveStep.Edits)) {
            return TransitionOutcomes.fromCapture(check);
        }
        if (stale.isEmpty()) {
            if (context.guards().mustBeRecorded(call)) {
                return TransitionOutcomes.nothingRecorded(call, receipt);
            }
            return new Result.Performed(commitId, call.key(), null);
        }
        return rewrite(call, receipt, null);
    }

    /**
     * Saves the transition of a call that found no draft of its caller from the step alone: the save fetches and
     * applies the step to the tip of every attempt, so the checks of the step see what another call pushed meanwhile,
     * and it returns the tip when the tip holds what the step writes. An expected path that is no path of a repository and an
     * expected blob id that is no full object id end the call first, as the save of a draft does ({@link ExpectedDocument#malformed}).
     *
     * @param call    the transition
     * @param receipt the receipt of the call, into which what the save recorded is carried over
     * @param watch   what tells whether a draft of the caller arrived: the save refuses an attempt that finds it
     *                ({@link DraftWatch#watching})
     * @return {@link Result.Performed} with the commit the transition continues with, or the result that ends it
     */
    Result fromStep(TransitionCall call, SaveReceipt receipt, DraftWatch watch) {
        Optional<Result> malformed = ExpectedDocument.malformed(call);
        return malformed.isPresent() ? malformed.get() : rewrite(call, receipt, watch);
    }

    /**
     * Tells whether the draft of a caller arrived during a call that found none, and keeps that it did. A save from the
     * step alone reads no draft, so a draft written after the call found none would stay unsaved beside a performed
     * transition: the watch refuses the attempt that meets it, and the call saves through the draft as for a draft
     * that was there from the start.
     */
    static final class DraftWatch {

        private final BooleanSupplier exists;
        private boolean arrived;
        private @Nullable ReadFailure failed;

        /**
         * Creates the watch of one call.
         *
         * @param exists whether the draft of the caller exists; it may throw {@link ReadFailure}
         */
        DraftWatch(BooleanSupplier exists) {
            this.exists = exists;
        }

        /** Whether a save from the step was refused because the draft arrived. */
        boolean arrived() {
            return arrived;
        }

        /**
         * A step that asks on every attempt whether the draft exists and refuses the attempt when it does or when
         * the clone cannot be read, and applies the step otherwise.
         *
         * @param step the step of the save
         * @return the watching step
         */
        SaveStep watching(SaveStep step) {
            return attempt -> {
                try {
                    if (exists.getAsBoolean()) {
                        arrived = true;
                        return new SaveStep.Refusal();
                    }
                } catch (ReadFailure e) {
                    failed = e;
                    return new SaveStep.Refusal();
                }
                return step.apply(attempt);
            };
        }
    }

    /**
     * Writes what a transition writes through a save from a fresh step alone, which makes the edits again on every
     * attempt, from the tip it commits on; its commit is carried over into the receipt
     * ({@link TransitionSave#takeOver}). The file the caller expects is compared on every attempt
     * ({@link ExpectedDocument}).
     */
    private Result rewrite(TransitionCall call, SaveReceipt receipt, @Nullable DraftWatch watch) {
        var step = context.step(call, () -> FormsResult.ok(Map.of()));
        var expected = new ExpectedDocument(call);
        SaveStep compared = expected.comparing(step);
        SaveStep applied = watch == null ? compared : watch.watching(compared);
        var rewriteReceipt = new SaveReceipt();
        SaveResult result;
        try {
            result = writer.saveFromStep(call.caller(), call.commitAttestation(), call.key(),
                    call.change().message(), applied, rewriteReceipt);
        } finally {
            TransitionSave.takeOver(receipt, rewriteReceipt);
        }
        if (watch != null && watch.failed != null) {
            return TransitionOutcomes.readFailed(watch.failed);
        }
        if (watch != null && watch.arrived) {
            return new Result.NotPerformed(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.CONFLICT)),
                    TransitionGuards.DRAFT_CONTENT);
        }
        @Nullable Result conflict = expected.conflict();
        if (conflict != null) {
            return conflict;
        }
        return switch (result) {
            case SaveResult.Saved(String commitId) -> !step.wrote(commitId) && context.guards().mustBeRecorded(call)
                    ? TransitionOutcomes.nothingRecorded(call, receipt)
                    : new Result.Performed(commitId, call.key(), null);
            case SaveResult.Conflicting(List<String> paths) -> new Result.Conflicting(paths);
            case SaveResult.NotSaved notSaved -> TransitionOutcomes.refused(step, notSaved);
        };
    }

    /** The edits whose content differs from the file the saved commit holds at their path. */
    private static List<GitTreeEdit> stale(SaveStep.Attempt view, List<GitTreeEdit> edits) {
        List<GitTreeEdit> stale = new ArrayList<>();
        for (GitTreeEdit edit : edits) {
            if (edit instanceof GitTreeEdit.Put put
                    && !Arrays.equals(view.content(put.path()).orElse(null), put.content())) {
                stale.add(put);
            }
        }
        return stale;
    }
}
