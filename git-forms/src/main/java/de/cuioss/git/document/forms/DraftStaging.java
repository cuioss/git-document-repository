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
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.CloneReader.ReadFailure;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import org.jspecify.annotations.Nullable;

/**
 * The draft of a transition on {@code save} or {@code finalize} before its save: the file the draft started from, the
 * base of the merge of {@link StateMerge}, and the draft of the caller's edits with the file of the document or entry
 * recording its kind, and, for a {@code complete} or {@code reopen} (GDR-FORMS-5), the part of the stage with
 * {@code gdr.completion} added or removed. The state of the document is no part of a draft: it lies in the status
 * ({@link DocumentStatus}), which the step of the save writes.
 */
final class DraftStaging {

    /** The message of the draft commit that restores the draft of a transition that was not performed. */
    private static final String RESTORE_MESSAGE = "Restore the draft of a transition that was not performed";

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
     * The decoded file the draft started from, the base of the merge of {@link StateMerge}: the file at the commit the
     * changes of the draft count from ({@link CloneReader#startCommit}), the draft commit a former save applied, else
     * the merge base of the draft and the branch of the key; the tip of that branch for a draft that does not exist
     * yet, which has changed nothing; empty for a draft that shares no commit with the branch, which deletes nothing of
     * it, and when there is no file.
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
     * Writes the caller's edits and the file of the document or entry with the id of the kind (GDR-FORMS-15) as a
     * draft; the step makes the final content of that file on every attempt and writes the status. For a stage
     * operation,
     * and for a transition whose write overtook one of the author (below), the draft commit the write made is recorded
     * together with, at every written path, the content and mode it staged and the file with its mode that the first
     * parent of that commit holds there, so that {@link #restore} can put the earlier files back when the transition is
     * not performed, at the paths no later draft write changed. The
     * earlier files are read from the first parent of the commit {@link StoreWriter#draft} returned, the draft tip the
     * write applied the edits onto, or the target branch or {@code main} a new draft started from, and not from a read
     * before the write: draft writes take no lock, so an autosave of the author that lands between such a read and the
     * write would otherwise be reverted by a restore. A commit without a parent held no file, so every staged path is
     * restored by its deletion. When the first parent cannot be read after the write, the restore reports
     * {@link Restoration#FAILED} and writes nothing.
     * <p>
     * The write puts whole files, so it must not overtake a write it did not see. The files read before it, the file
     * of the document or entry unless the caller edits it and the part of a stage operation, are compared with what the
     * first parent of the written commit holds. A file that differs changed after it was read: the author wrote the
     * draft meanwhile, an autosave for example, or, where there was no draft yet, the branch the new draft starts from
     * moved. The transition is {@link Result.Conflicting} at those paths, and its draft is restored as that of an
     * operation that is not performed, best effort, to what it held right before the write; the caller performs the
     * transition again. A first parent that cannot be read for this comparison ends the transition with the failed
     * read.
     *
     * @param call     the transition
     * @param draftRef the full name of the draft reference
     * @return the written draft with what restores it and, when the transition must not go on, the result that ends
     *         it; or the result that ends the transition before anything was written
     */
    Drafted draftOf(TransitionCall call, String draftRef) {
        String documentPath = call.documentPath();
        EditSplit split = EditSplit.of(call.change().edits(), documentPath);
        Optional<byte[]> content;
        try {
            content = split.edited ? split.content : draftContent(draftRef, call.key(), documentPath);
        } catch (ReadFailure e) {
            return Drafted.ended(TransitionOutcomes.readFailed(e));
        }
        Map<String, Optional<byte[]>> read = new LinkedHashMap<>();
        if (!split.edited) {
            read.put(documentPath, content);
        }
        List<GitTreeEdit> edits = new ArrayList<>(split.others);
        TransitionCall.@Nullable StageOperation operation = call.stageOperation();
        if (operation != null) {
            @Nullable Result staged = stagePart(call, operation, draftRef, edits, read);
            if (staged != null) {
                return Drafted.ended(staged);
            }
        }
        FormsResult<byte[]> encoded = withKind(content, documentPath);
        if (!encoded.isOk()) {
            return Drafted.ended(new Result.NotPerformed(encoded.outcome(), Objects.requireNonNull(encoded.detail())));
        }
        edits.add(new GitTreeEdit.Put(documentPath, Objects.requireNonNull(encoded.value())));
        StoreResult<String> drafted = writer.draft(call.caller(), call.key(), edits, call.change().message());
        if (!drafted.isOk()) {
            return Drafted.ended(TransitionOutcomes.passOn(drafted));
        }
        String commitId = Objects.requireNonNull(drafted.value());
        List<String> overtaken;
        try {
            overtaken = overtaken(commitId, read);
        } catch (ReadFailure e) {
            return new Drafted(null, new Restoring(draftRef, commitId, null), TransitionOutcomes.readFailed(e));
        }
        if (operation == null && overtaken.isEmpty()) {
            return new Drafted(null, null, null);
        }
        @Nullable Result refused = overtaken.isEmpty() ? null : new Result.Conflicting(overtaken);
        try {
            return new Drafted(null, new Restoring(draftRef, commitId, restoring(commitId, edits)), refused);
        } catch (ReadFailure _) {
            // the draft is written; what it held before cannot be told, so a restore reports FAILED and writes nothing
            return new Drafted(null, new Restoring(draftRef, commitId, null), refused);
        }
    }

    /**
     * The file of the document or entry with the id of the kind.
     *
     * @param content      the content of the file as edited or as the draft holds it, empty for none
     * @param documentPath the path of the file
     * @return the content to write, or the passed-on {@link StoreOutcome#MALFORMED} naming the file for content that
     *         cannot be decoded and for a file whose YAML would be longer than the reader takes
     */
    private FormsResult<byte[]> withKind(Optional<byte[]> content, String documentPath) {
        Map<String, @Nullable Object> document = new LinkedHashMap<>();
        if (content.isPresent()) {
            StoreResult<Map<String, @Nullable Object>> decoded = context.codec().decode(content.get());
            if (!decoded.isOk()) {
                return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, documentPath + ": " + decoded.detail()));
            }
            document.putAll(Objects.requireNonNull(decoded.value()));
        }
        Reserved.put(document, Reserved.KIND_KEY, context.kindId());
        return context.codec().encode(document, documentPath);
    }

    /**
     * The paths whose file the first parent of the written draft commit holds differently from what was read before
     * the write, which therefore overtook a write of the author.
     *
     * @param commitId the full id of the draft commit the call wrote
     * @param read     the content read before the write by path, empty for a path that held no file
     * @return the overtaken paths, empty when there are none
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    private List<String> overtaken(String commitId, Map<String, Optional<byte[]>> read) {
        CloneReader clone = context.reader();
        Optional<String> parent = clone.firstParent(commitId);
        List<String> overtaken = new ArrayList<>();
        read.forEach((path, content) -> {
            Optional<byte[]> held = parent.flatMap(id -> clone.readAt(id, path));
            if (!Arrays.equals(held.orElse(null), content.orElse(null))) {
                overtaken.add(path);
            }
        });
        return overtaken;
    }

    /**
     * Restores the author's draft after a stage operation that was not performed (GDR-FORMS-5), and after a transition
     * whose draft write overtook a change it had not read: one more draft commit puts back, at the paths the draft
     * write of {@link #draftOf} changed, the file the first parent of the draft commit that write made holds
     * there, the draft as it was right before the write or the branch a new draft started from, with its content and its
     * mode
     * (regular, executable or symbolic link), and deletes a path that held none. So the staged part with
     * {@code gdr.completion} added or removed, the file of the document or entry and the caller's edits of the call
     * leave no change behind: the next save or stage operation of the author sees the draft as it was before the call,
     * and a draft the call created holds no change. The draft's changes are those since the commit it started from, so
     * the two commits leave none.
     * <p>
     * Draft writes take no lock against a running save, so the author may have written the draft again meanwhile, an
     * autosave for example. The restore does not overwrite a write it sees: when the tip of the draft is still the
     * commit the call wrote, every path is restored; when the tip is a later draft commit that has the call's commit in
     * its history, a path is restored only when the draft still holds exactly what the call staged there, the same
     * content with the same mode, and a path a later write changed, its content or its mode, is left as that write left
     * it. Only the call's draft line is restored: a draft whose tip does not have the call's commit in its history, one
     * written again after a save deleted the draft, started from another commit, a pushed one that carries what the
     * call staged for example, and is left as it is. A draft that no longer exists is not written again. The
     * restore is best effort: a failed read of the clone or a failed draft write leaves the draft as it is, and the
     * result of the transition is reported either way; what happened is returned, never thrown. A restore for a caller
     * whose pseudonym the directory answers differently now than when the call staged is {@link Restoration#SKIPPED}:
     * it writes nothing, and the staged edits stay in the draft of the first pseudonym.
     * <p>
     * The restore is written only onto the tip of the draft it read ({@link StoreWriter#restoreDraft}): the tip is read
     * once, the paths are compared at that commit, and the restoring commit becomes its child or is not written. A
     * draft write that lands in between, an autosave for example, is therefore never part of what the restore takes
     * back or lets count as applied; the draft is then left as that write left it and the restore is
     * {@link Restoration#FAILED}.
     * <p>
     * A save whose push was not acknowledged may be published all the same, and a restore on top of the commit it applied
     * would then be a change of the author that reverts it. What such a save applied is the commit the call wrote, or
     * a later one that carries it when the author wrote the draft before the save read it
     * ({@link CloneReader#unsettled}). So the restoring commit counts as applied in the place of the applied commit:
     * the store moves the record of the save before it moves the draft, and leaves the draft where it is when the
     * record cannot be written. A published save stays, and of one that was not published nothing is left. A
     * restoring commit that would follow a draft write the save did not apply cannot count so, since that write is not
     * published. The draft is then left as it is and the restore is {@link Restoration#FAILED}. A transition that is
     * no stage operation and overtook no write restores nothing.
     *
     * @param call    the transition that was not performed
     * @param drafted the draft its call wrote
     * @return what the restore did
     */
    Restoration restore(TransitionCall call, Drafted drafted) {
        @Nullable Restoring restoring = drafted.restoring();
        if (restoring == null) {
            return Restoration.NOTHING;
        }
        @Nullable List<PathRestore> paths = restoring.paths();
        if (paths == null) {
            return Restoration.FAILED;
        }
        if (paths.isEmpty()) {
            return Restoration.NOTHING;
        }
        List<GitTreeEdit> edits;
        String tip;
        try {
            CloneReader clone = context.reader();
            Optional<String> read = clone.tip(restoring.draftRef());
            if (read.isEmpty()) {
                return Restoration.SKIPPED;
            }
            tip = read.get();
            // a save that may be published applied the commit of the call, or a later one that carries it: only a
            // restore right on top of what it applied can count as applied in its place
            for (String applied : clone.unsettled(restoring.draftRef(), restoring.commitId())) {
                if (!applied.equals(tip)) {
                    return Restoration.FAILED;
                }
            }
            edits = restoreEdits(restoring, paths, tip);
        } catch (ReadFailure _) {
            return Restoration.FAILED;
        }
        if (edits.isEmpty()) {
            return Restoration.SKIPPED;
        }
        StoreResult<String> restored = writer.restoreDraft(call.caller(), call.key(), edits,
                restoring.commitId(), tip, RESTORE_MESSAGE);
        if (!restored.isOk()) {
            // the directory answers another pseudonym than the call staged under: that draft is not this author's to
            // write into, so nothing is restored there, and nothing is redirected
            return Caller.IDENTITY_CHANGED.equals(restored.detail()) ? Restoration.SKIPPED : Restoration.FAILED;
        }
        return edits.size() == paths.size() ? Restoration.RESTORED : Restoration.PARTLY_RESTORED;
    }

    /**
     * The edits that restore the draft, by the rules of {@link #restore}: every restoring edit when the tip of the draft
     * is still the commit the call wrote; only those of the paths that still hold exactly what the call staged when the
     * tip is a later draft commit with the call's commit in its history; none when its tip does not have the call's
     * commit in its history.
     *
     * @param restoring what restores the draft
     * @param paths     its restoring edits, not empty
     * @param tip       the full id of the tip of the draft, read once for the whole restore
     * @return the edits to write, in the order of {@code paths}; empty when nothing is to be put back
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    private List<GitTreeEdit> restoreEdits(Restoring restoring, List<PathRestore> paths, String tip) {
        CloneReader clone = context.reader();
        boolean untouched = tip.equals(restoring.commitId());
        if (!untouched && !clone.contains(tip, restoring.commitId())) {
            return List.of();
        }
        List<GitTreeEdit> edits = new ArrayList<>(paths.size());
        for (PathRestore path : paths) {
            if (untouched || path.holdsStaged(clone.fileAt(tip, path.path()))) {
                edits.add(path.restore());
            }
        }
        return edits;
    }

    /**
     * Restores the author's draft after the step or the save of a stage operation threw, as {@link #restore} does,
     * unless the save applied the draft the call wrote. The exception alone does not tell whether anything was
     * pushed: an exception of a {@link de.cuioss.git.document.store.CommitListener} or an
     * {@link de.cuioss.git.document.store.IndexContributor} leaves the save after the remote accepted the push and the
     * store settled the draft, and it also leaves a save that pushed nothing, since the references the fetches of its
     * attempts moved reach the listeners and contributors as well; such a save applied no draft. So the Git state
     * decides: a draft the save deleted is not written again (as in
     * {@link #restore}), and of a draft the save kept because the author wrote it again meanwhile the clone records the
     * draft commit the save applied ({@link CloneReader#applied}): the commit
     * the call wrote or a later draft commit of the author that has it in its history; that draft is left as it is,
     * since the pushed commit carries what the call staged. A draft of which no applied commit or only
     * an earlier one is recorded was not applied by this save and is restored, as far as {@link #restore} restores it: a draft
     * the save deleted and the author wrote again from the pushed commit, while a listener or contributor ran, has no
     * record but does not have the call's commit in its history, so it is left as that write left it,
     * the pushed commit and the draft carrying what the call staged. Best effort as {@link #restore}: a failed read of
     * the clone restores nothing, and what happened is returned, never thrown.
     *
     * @param call    the stage operation whose step or save threw
     * @param drafted the draft its call wrote
     * @return what the restore did; {@link Restoration#SKIPPED} for a draft the save applied
     */
    Restoration restoreUnapplied(TransitionCall call, Drafted drafted) {
        @Nullable Restoring restoring = drafted.restoring();
        if (restoring == null) {
            return Restoration.NOTHING;
        }
        @Nullable List<PathRestore> paths = restoring.paths();
        if (paths == null) {
            return Restoration.FAILED;
        }
        if (paths.isEmpty()) {
            return Restoration.NOTHING;
        }
        try {
            if (applied(call, restoring)) {
                return Restoration.SKIPPED;
            }
        } catch (ReadFailure _) {
            return Restoration.FAILED;
        }
        return restore(call, drafted);
    }

    /**
     * Whether a save applied the draft commit the call wrote: the newest draft commit a save applied
     * ({@link CloneReader#applied}) is that commit or a later draft commit that has it in its history.
     *
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    private boolean applied(TransitionCall call, Restoring restoring) {
        CloneReader clone = context.reader();
        Optional<String> applied = clone.applied(restoring.draftRef(), context.branchOf(call.key()));
        return applied.isPresent() && clone.contains(applied.get(), restoring.commitId());
    }

    /**
     * What restores the draft at the path of every edit, the last edit of a path counting: the file the first parent of
     * the draft commit the call wrote holds there, with its content and its mode (regular, executable or symbolic
     * link), or a deletion of a path that holds none, together with the put the edit stages, its content and its mode;
     * an edit that deletes a path holding none restores nothing.
     *
     * @param commitId the full id of the draft commit the call wrote
     * @param edits    the edits that commit applied
     * @throws ReadFailure for an I/O failure while reading the clone, a gitlink at a path included
     */
    private List<PathRestore> restoring(String commitId, List<GitTreeEdit> edits) {
        Map<String, GitTreeEdit> last = new LinkedHashMap<>();
        for (GitTreeEdit edit : edits) {
            last.put(edit.path(), edit);
        }
        CloneReader clone = context.reader();
        Optional<String> parent = clone.firstParent(commitId);
        List<PathRestore> restore = new ArrayList<>(last.size());
        for (GitTreeEdit edit : last.values()) {
            Optional<GitTreeEdit.Put> held = parent.isEmpty() ? Optional.empty()
                    : clone.fileAt(parent.get(), edit.path());
            GitTreeEdit.@Nullable Put staged = edit instanceof GitTreeEdit.Put put ? put : null;
            if (held.isPresent()) {
                restore.add(new PathRestore(held.get(), staged));
            } else if (staged != null) {
                restore.add(new PathRestore(new GitTreeEdit.Delete(edit.path()), staged));
            }
        }
        return restore;
    }

    /**
     * Stages the part of the stage of a {@code complete} or {@code reopen} (GDR-FORMS-5), with {@code gdr.completion}
     * added or removed, so the save has a change: the part the call itself edits, else the part as the draft of the
     * author, else the branch of the key, holds it. An edit of the part in the call is the content of the part the
     * operation writes, so one call saves and completes it: its last put counts, and a deletion gives a part without
     * fields. The step writes this staged part, with the draft's edits, on every attempt, adding or removing
     * {@code gdr.completion} again, and validates it as every content of the part.
     * A caller's put by blob id of the part is not taken as its content: it reaches the draft write, which the store
     * refuses with nothing written (GDR-STORE-27).
     * An operation that is not performed, refused by its step or not saved, has the draft restored ({@link #restore}),
     * best effort: the staged part is taken back unless a later draft write of the author changed the part meanwhile,
     * which is then left as that write left it, or the restore fails; a part that cannot be decoded, of the call or
     * of the draft, ends the operation before anything is written.
     *
     * @param call      the stage operation
     * @param operation the operation and its stage
     * @param draftRef  the full name of the draft reference
     * @param edits     the edits of the draft, to which the part is added
     * @param read      the content read before the write by path, to which that of the part is added
     * @return {@code null} when the part was staged, otherwise the result that ends the operation: the failed read of
     *         the clone, or the passed-on {@link StoreOutcome#MALFORMED} for a part that cannot be decoded and for one
     *         whose YAML would be longer than the reader takes
     */
    private @Nullable Result stagePart(TransitionCall call, TransitionCall.StageOperation operation, String draftRef,
            List<GitTreeEdit> edits, Map<String, Optional<byte[]>> read) {
        Stage stage = operation.stage();
        String partPath = context.partPath(call.key(), stage);
        // a put by blob id stays, so the store refuses it (GDR-STORE-27) instead of the part replacing it unseen
        List<GitTreeEdit> own = edits.stream()
                .filter(edit -> edit.path().equals(partPath) && !(edit instanceof GitTreeEdit.PutBlob)).toList();
        edits.removeAll(own);
        Optional<GitTreeEdit.Put> held;
        try {
            held = context.reader().file(heldRef(draftRef, call.key()), partPath);
        } catch (ReadFailure e) {
            return TransitionOutcomes.readFailed(e);
        }
        read.put(partPath, held.map(GitTreeEdit.Put::content));
        Optional<GitTreeEdit.Put> source = own.isEmpty() ? held : edited(own.getLast());
        Optional<byte[]> content = source.map(GitTreeEdit.Put::content);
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
            Reserved.put(part, Stages.COMPLETION, call.completion());
        } else {
            Reserved.remove(part, Stages.COMPLETION);
        }
        FormsResult<byte[]> encoded = partCodec.encode(part, partPath);
        if (!encoded.isOk()) {
            return new Result.NotPerformed(encoded.outcome(), Objects.requireNonNull(encoded.detail()));
        }
        edits.add(new GitTreeEdit.Put(partPath, Objects.requireNonNull(encoded.value()),
                StageChecks.keptMode(source.map(GitTreeEdit.Put::mode))));
        return null;
    }

    /** The file an edit of the call gives: that of a put, none for a deletion. */
    private static Optional<GitTreeEdit.Put> edited(GitTreeEdit edit) {
        return edit instanceof GitTreeEdit.Put put ? Optional.of(put) : Optional.empty();
    }

    /**
     * Reads a file of the document or entry from the draft of the author, else from the branch of the key.
     *
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    private Optional<byte[]> draftContent(String draft, DocumentKey key, String path) {
        return context.reader().read(heldRef(draft, key), path);
    }

    /** The reference that holds the files of the author: the draft when it exists, else the branch of the key. */
    private String heldRef(String draft, DocumentKey key) {
        return context.reader().exists(draft) ? draft : context.branchOf(key);
    }

    /**
     * The draft a save wrote, or the result that ended the transition before anything was written.
     *
     * @param ended     the result that ended the transition; {@code null} when the draft was written
     * @param restoring what restores the draft, for {@link #restore}; {@code null} for a transition that is no stage
     *                  operation and overtook no write, and when the transition ended
     * @param refused   the result that ends the transition although the draft was written, after the draft is
     *                  restored; {@code null} when the transition goes on to its save
     */
    record Drafted(@Nullable Result ended, @Nullable Restoring restoring, @Nullable Result refused) {

        /** The draft of a transition that ended before anything was written. */
        static Drafted ended(Result result) {
            return new Drafted(result, null, null);
        }
    }

    /**
     * What restores the draft of a transition: the draft reference, the draft commit the call wrote and, per path
     * the call wrote, the restoring edit with the content the call staged there.
     *
     * @param draftRef the full name of the draft reference
     * @param commitId the full id of the draft commit the call wrote
     * @param paths    the restoring edits with the staged content, one per path; {@code null} when the first parent of
     *                 the draft commit could not be read, so nothing is known to restore and a restore reports
     *                 {@link Restoration#FAILED}
     */
    record Restoring(String draftRef, String commitId, @Nullable List<PathRestore> paths) {

        /**
         * Copies the paths.
         *
         * @param draftRef the full name of the draft reference
         * @param commitId the full id of the draft commit
         * @param paths    the restoring edits, {@code null} when they could not be captured
         */
        Restoring {
            paths = paths == null ? null : List.copyOf(paths);
        }
    }

    /**
     * The restoring edit of one path, a put of the content and the mode the draft held there before the call or a
     * deletion, and the put the call staged there, {@code null} when the call deleted it.
     *
     * @param restore the edit that puts back what the draft held before the call, with its mode
     * @param staged  the put the call staged, with its content and its mode, {@code null} for a deletion
     */
    record PathRestore(GitTreeEdit restore, GitTreeEdit.@Nullable Put staged) {

        /** The path. */
        String path() {
            return restore.path();
        }

        /**
         * Whether the draft still holds exactly what the call staged at the path: the same content with the same mode,
         * or no file for a deletion.
         *
         * @param current the file the draft holds now with its mode, empty when it holds none
         */
        boolean holdsStaged(Optional<GitTreeEdit.Put> current) {
            GitTreeEdit.@Nullable Put expected = staged;
            return expected == null ? current.isEmpty() : current.filter(expected::equals).isPresent();
        }
    }

    /** What {@link #restore} did; the result of the transition is the same in every case. */
    enum Restoration {
        /** There was nothing to restore: no stage operation and no overtaken write, or no path to put back. */
        NOTHING,
        /** Every path the call wrote was put back. */
        RESTORED,
        /** Only the paths no later draft write changed were put back. */
        PARTLY_RESTORED,
        /**
         * Nothing was put back: a later draft write changed every path, the draft no longer exists, its tip does not
         * have the call's draft commit in its history, a save whose step or save threw applied it
         * ({@link #restoreUnapplied}), or the person directory answers another pseudonym than the call staged under, so
         * the restore is no write into that author's draft and the staged edits stay in the draft of the first
         * pseudonym ({@link Caller#IDENTITY_CHANGED}).
         */
        SKIPPED,
        /**
         * Nothing was put back: the clone could not be read, the files the draft held before the call's draft commit
         * could not be read after it, the draft write failed for another reason, or the author wrote the draft again
         * while a save that was not acknowledged applied it. Also when such a save applied the draft and the clone could
         * not record that the restoring commit counts in its place.
         */
        FAILED
    }

    /**
     * The caller's edits split at the file of the document or entry: the edits of every other path in the caller's
     * order, whether the caller edited that file, and the content of the caller's last edit of it (empty for a
     * deletion or when not edited). Only a {@link GitTreeEdit.Put} or a {@link GitTreeEdit.Delete} of that file is
     * taken out: a {@link GitTreeEdit.PutBlob} stays among the others, so the draft write hands it to the store, which
     * refuses a put by blob id from a caller with nothing written (GDR-STORE-27), instead of it being read as a deletion.
     */
    private static final class EditSplit {

        private final List<GitTreeEdit> others = new ArrayList<>();
        private boolean edited;
        private Optional<byte[]> content = Optional.empty();

        static EditSplit of(List<GitTreeEdit> edits, String documentPath) {
            var split = new EditSplit();
            for (GitTreeEdit edit : edits) {
                switch (edit) {
                    case GitTreeEdit.Put put when put.path().equals(documentPath) -> {
                        split.edited = true;
                        split.content = Optional.of(put.content());
                    }
                    case GitTreeEdit.Delete delete when delete.path().equals(documentPath) -> {
                        split.edited = true;
                        split.content = Optional.empty();
                    }
                    default -> split.others.add(edit);
                }
            }
            return split;
        }
    }
}
