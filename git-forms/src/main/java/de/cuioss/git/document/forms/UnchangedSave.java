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
import java.util.Objects;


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
 * The verification of a save of {@link DocumentTransitions} that ran no step, because its draft changed nothing: the
 * checks of the step applied to the saved commit, and the rewrite of an output that is stale on that commit through a
 * second draft and save.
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
     * ({@link TransitionGuards#mustBeRecorded}); otherwise its output is stale, and the edits are written through a
     * second draft and save with a fresh step, whose commit the transition continues with. When another call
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
        return rewrite(call, view, stale, receipt);
    }

    /**
     * Writes the regenerated edits of a stale saved commit through a second draft and save with a fresh step, whose
     * commit is carried over into the receipt ({@link TransitionSave#takeOver}).
     */
    private Result rewrite(TransitionCall call, SaveStep.Attempt view, List<GitTreeEdit> stale, SaveReceipt receipt) {
        StoreResult<Map<String, @Nullable Object>> saved;
        try {
            saved = context.codec().decode(view.content(call.documentPath()).orElseThrow());
        } catch (ReadFailure e) {
            return TransitionOutcomes.readFailed(e);
        }
        StoreResult<String> drafted = writer.draft(call.caller(), call.key(), stale, call.change().message());
        if (!drafted.isOk()) {
            return TransitionOutcomes.passOn(drafted);
        }
        FormsResult<Map<String, @Nullable Object>> base = FormsResult.ok(
                Objects.requireNonNull(saved.value(), "the verification decoded the saved file"));
        var step = context.step(call, () -> base);
        var rewriteReceipt = new SaveReceipt();
        SaveResult result;
        try {
            result = writer.save(call.caller(), call.commitAttestation(), call.key(), Map.of(),
                    call.change().message(), step, rewriteReceipt);
        } finally {
            TransitionSave.takeOver(receipt, rewriteReceipt);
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
