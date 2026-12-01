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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.TreeEdit;
import de.cuioss.git.document.forms.CloneReader.ReadFailure;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import org.jspecify.annotations.Nullable;

/**
 * The draft of a transition on {@code save} or {@code release} before its save: the file the draft started from, the
 * base of the merge of {@link StateMerge}, and the draft of the caller's edits with the file of the document or entry
 * carrying the state the transition goes to, and, for a {@code complete} or {@code reopen} (GDR-FORMS-5), the part of
 * the stage with {@value Stages#COMPLETION} added or removed.
 */
final class DraftStaging {

    /** The message of the draft commit that restores the draft of a stage operation that was not performed. */
    private static final String RESTORE_MESSAGE = "Restore the draft of a stage operation that was not performed";

    private final StoreWriter writer;
    private final TransitionContext context;

    /**
     * Creates the staging of the drafts of a kind.
     *
     * @param writer  the write path of the repository of the kind
     * @param context the kind and the reader of the writer's bare clone
     */
    DraftStaging(StoreWriter writer, TransitionContext context) {
        this.writer = writer;
        this.context = context;
    }

    /**
     * The decoded file the draft started from, the base of the merge of {@link StateMerge}: the file at the merge base
     * of the draft and the branch of the key when the draft exists and they have a common commit, else the file on that
     * branch ({@link CloneReader#startedFrom(String, String, String)}), so that a draft that does not exist yet has
     * changed nothing; empty when there is no file.
     *
     * @param draft        the full name of the draft reference
     * @param key          the document or entry
     * @param documentPath the path of its file
     * @return the decoded file, or the passed-on {@link StoreOutcome#MALFORMED} for a file that cannot be decoded
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    FormsResult<Map<String, @Nullable Object>> base(String draft, DocumentKey key, String documentPath) {
        Optional<byte[]> content = context.reader().startedFrom(draft, context.branchOf(key), documentPath);
        if (content.isEmpty()) {
            return FormsResult.ok(Map.of());
        }
        StoreResult<Map<String, @Nullable Object>> decoded = context.codec().decode(content.get());
        if (!decoded.isOk()) {
            return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, documentPath + ": " + decoded.detail()));
        }
        return FormsResult.ok(Objects.requireNonNull(decoded.value()));
    }

    /**
     * Writes the caller's edits and the file of the document or entry with the state {@code to} as a draft, so the
     * draft always has a change; the step makes the final content of that file on every attempt. For a stage operation
     * the files the draft held at every written path are read before the write, so that {@link #restore} can put them
     * back when the operation is not performed.
     *
     * @param call     the transition
     * @param draftRef the full name of the draft reference
     * @return the written draft with its restoring edits, or the result that ends the transition, in which case nothing
     *         was written
     */
    Drafted draftWithState(TransitionCall call, String draftRef) {
        String documentPath = call.documentPath();
        EditSplit split = EditSplit.of(call.change().edits(), documentPath);
        Optional<byte[]> content;
        try {
            content = split.edited ? split.content : draftContent(draftRef, call.key(), documentPath);
        } catch (ReadFailure e) {
            return Drafted.ended(TransitionOutcomes.readFailed(e));
        }
        List<TreeEdit> edits = new ArrayList<>(split.others);
        TransitionCall.@Nullable StageOperation operation = call.stageOperation();
        if (operation != null) {
            @Nullable Result staged = stagePart(call, operation, draftRef, edits);
            if (staged != null) {
                return Drafted.ended(staged);
            }
        }
        Map<String, @Nullable Object> document = new LinkedHashMap<>();
        if (content.isPresent()) {
            StoreResult<Map<String, @Nullable Object>> decoded = context.codec().decode(content.get());
            if (!decoded.isOk()) {
                return Drafted.ended(new Result.NotPerformed(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                        documentPath + ": " + decoded.detail()));
            }
            document.putAll(Objects.requireNonNull(decoded.value()));
        }
        document.put(TransitionStep.STATE, call.transition().to());
        edits.add(new TreeEdit.Put(documentPath, context.codec().encode(document)));
        List<TreeEdit> restore;
        try {
            restore = operation == null ? List.of() : restoring(draftRef, call.key(), edits);
        } catch (ReadFailure e) {
            return Drafted.ended(TransitionOutcomes.readFailed(e));
        }
        StoreResult<String> drafted = writer.draft(call.author(), call.key(), edits, call.change().message());
        return drafted.isOk() ? new Drafted(null, restore) : Drafted.ended(TransitionOutcomes.passOn(drafted));
    }

    /**
     * Restores the author's draft after a stage operation that was not performed (GDR-FORMS-5): one more draft commit
     * puts back, at every path the draft write of {@link #draftWithState} changed, the file the draft held before it,
     * else the file of the branch of the key, and deletes a path that held none. So the staged part with
     * {@value Stages#COMPLETION} added or removed, the file of the document or entry and the caller's edits of the call
     * leave no change behind: the next save or stage operation of the author sees the draft as it was before the call,
     * and a draft the call created holds no change. The draft's changes are those since the commit it started from, so
     * the two commits leave none. The restore is best effort, as a further draft write it can fail like any other; the
     * result of the operation is reported either way. A transition that is no stage operation restores nothing.
     *
     * @param call    the stage operation that was not performed
     * @param drafted the draft its call wrote
     */
    void restore(TransitionCall call, Drafted drafted) {
        if (!drafted.restore().isEmpty()) {
            writer.draft(call.author(), call.key(), drafted.restore(), RESTORE_MESSAGE);
        }
    }

    /**
     * The edits that put back what the draft of the author, else the branch of the key, holds at the path of every edit:
     * the file, or a deletion of a path that holds none; an edit that deletes a path holding none restores nothing.
     *
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    private List<TreeEdit> restoring(String draftRef, DocumentKey key, List<TreeEdit> edits) {
        List<TreeEdit> restore = new ArrayList<>(edits.size());
        for (TreeEdit edit : edits) {
            Optional<byte[]> held = draftContent(draftRef, key, edit.path());
            if (held.isPresent()) {
                restore.add(new TreeEdit.Put(edit.path(), held.get()));
            } else if (!(edit instanceof TreeEdit.Delete)) {
                restore.add(new TreeEdit.Delete(edit.path()));
            }
        }
        return restore;
    }

    /**
     * Stages the part of the stage of a {@code complete} or {@code reopen} (GDR-FORMS-5): the part as the draft of the
     * author, else the branch of the key, holds it, with {@value Stages#COMPLETION} added or removed, so the save has a
     * change; a caller's edit of the part in the call itself is replaced by the part the draft holds. The step writes
     * this staged part, with the draft's edits, on every attempt, adding or removing {@value Stages#COMPLETION} again.
     * The staged part stays in the draft only while the operation runs: an operation that is not performed, refused by
     * its step or not saved, has the draft restored ({@link #restore}), so no staged {@value Stages#COMPLETION} is left
     * for a later save to be refused for; a part that cannot be decoded ends the operation before anything is written.
     *
     * @param call      the stage operation
     * @param operation the operation and its stage
     * @param draftRef  the full name of the draft reference
     * @param edits     the edits of the draft, to which the part is added
     * @return {@code null} when the part was staged, otherwise the result that ends the operation: the failed read of
     *         the clone, or the passed-on {@link StoreOutcome#MALFORMED} for a part that cannot be decoded
     */
    private @Nullable Result stagePart(TransitionCall call, TransitionCall.StageOperation operation, String draftRef,
            List<TreeEdit> edits) {
        Stage stage = operation.stage();
        String partPath = context.partPath(call.key(), stage);
        edits.removeIf(edit -> edit.path().equals(partPath));
        Optional<byte[]> content;
        try {
            content = draftContent(draftRef, call.key(), partPath);
        } catch (ReadFailure e) {
            return TransitionOutcomes.readFailed(e);
        }
        YamlDocumentCodec partCodec = context.codec().part(stage.part());
        Map<String, @Nullable Object> part = new LinkedHashMap<>();
        if (content.isPresent()) {
            StoreResult<Map<String, @Nullable Object>> decoded = partCodec.decode(content.get());
            if (!decoded.isOk()) {
                return new Result.NotPerformed(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                        partPath + ": " + decoded.detail());
            }
            part.putAll(Objects.requireNonNull(decoded.value()));
        }
        if (operation.operation() == TransitionCall.Operation.COMPLETE) {
            part.put(Stages.COMPLETION, call.completion());
        } else {
            part.remove(Stages.COMPLETION);
        }
        edits.add(new TreeEdit.Put(partPath, partCodec.encode(part)));
        return null;
    }

    /**
     * Reads a file of the document or entry from the draft of the author, else from the branch of the key.
     *
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    private Optional<byte[]> draftContent(String draft, DocumentKey key, String path) {
        CloneReader clone = context.reader();
        return clone.read(clone.exists(draft) ? draft : context.branchOf(key), path);
    }

    /**
     * The draft a save wrote, or the result that ended the transition before anything was written.
     *
     * @param ended   the result that ended the transition; {@code null} when the draft was written
     * @param restore the edits that put back what the draft held before the write, for {@link #restore}; empty for a
     *                transition that is no stage operation and when the transition ended
     */
    record Drafted(@Nullable Result ended, List<TreeEdit> restore) {

        /**
         * Copies the restoring edits.
         *
         * @param ended   the result that ended the transition, or {@code null}
         * @param restore the restoring edits
         */
        Drafted {
            restore = List.copyOf(restore);
        }

        /** The draft of a transition that ended before anything was written. */
        static Drafted ended(Result result) {
            return new Drafted(result, List.of());
        }
    }

    /**
     * The caller's edits split at the file of the document or entry: the edits of every other path in the caller's
     * order, whether the caller edited that file, and the content of the caller's last edit of it (empty for a
     * deletion or when not edited).
     */
    private static final class EditSplit {

        private final List<TreeEdit> others = new ArrayList<>();
        private boolean edited;
        private Optional<byte[]> content = Optional.empty();

        static EditSplit of(List<TreeEdit> edits, String documentPath) {
            var split = new EditSplit();
            for (TreeEdit edit : edits) {
                if (edit.path().equals(documentPath)) {
                    split.edited = true;
                    split.content = edit instanceof TreeEdit.Put put ? Optional.of(put.content()) : Optional.empty();
                } else {
                    split.others.add(edit);
                }
            }
            return split;
        }
    }
}
