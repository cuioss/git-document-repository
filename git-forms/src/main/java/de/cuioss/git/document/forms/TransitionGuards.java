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

import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.CloneReader.ReadFailure;
import de.cuioss.git.document.forms.DocumentTransitions.Change;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Trailer;
import de.cuioss.git.document.store.Ulid;
import org.jspecify.annotations.Nullable;

/**
 * The rules of a workflow that hold for the commit a call saves, whoever else writes meanwhile: the frozen state
 * (GDR-FORMS-17), the content of a finalized document, which only its reopening changes (GDR-FORMS-18), the reviewed
 * revision (GDR-FORMS-19), the conditions of the review (GDR-FORMS-20) and the right to save changed content
 * (GDR-FORMS-5). {@link TransitionRunner} applies them to the clone before
 * anything is written, so a call that saves and breaks one is refused before the verifier is called (a resumed
 * finalize, which saves nothing, is verified and fetched first), and {@link TransitionStep} applies them again to every attempt of the save, against the tip the attempt commits on: a document another writer
 * froze, a branch that moved on, a commit another call added or a draft written since the first check refuses the
 * attempt, and nothing is saved.
 * <p>
 * A detail names the rule, never a pseudonym, a commit, a state or a value (GDR-NFR-3). An I/O failure of the clone
 * is the passed-on {@link GitOutcome#FAILED}, its detail naming the kind of failure only.
 */
final class TransitionGuards {

    /** The detail of a write to a document or entry whose state is frozen. */
    static final String FROZEN = "document: frozen";

    /** The detail of a write to a document or entry whose state the workflow does not declare. */
    static final String UNDECLARED = "state: not declared by the workflow";

    /** The detail of a reviewed transition whose branch no longer holds what the reviewed commit holds. */
    static final String TIP_MOVED = "review: the branch has moved since the reviewed commit";

    /** The detail of a reviewed transition whose tip or whose named commit holds another revision than the named one. */
    static final String OTHER_REVISION = "review: the document is not at the reviewed revision";

    /** The detail of a reviewed revision of another form. */
    static final String NOT_A_REVISION = "review: not a revision";

    /** The detail of a reviewed transition that would save content of its own. */
    static final String OWN_CONTENT = "review: the call saves content of its own";

    /** The detail of a reviewed commit that is no full commit id. */
    static final String NOT_A_COMMIT_ID = "review: not a full commit id";

    /** The detail of a reviewed commit passed to a transition that writes no commit. */
    static final String NOT_REVIEWABLE = "review: not for the mechanism intermediate-save";

    /** The detail of a verdict that names no revision. */
    static final String VERDICT_UNNAMED = "review: a verdict names the revision it is given on";

    /** The detail of a note passed to a transition that records no verdict. */
    static final String NOTE_OF_NO_VERDICT = "review: only a verdict carries a note";

    /** The detail of a note that is blank or too long. */
    static final String NOT_A_NOTE = "review: a note is not blank and has at most " + ReviewRecords.MAX_NOTE_LENGTH
            + " characters";

    /** The detail of a repeat after a lost answer whose entry holds a file somebody changed since. */
    static final String ENTRY_CHANGED = "entry: a file the repeat writes was changed since the first call";

    /** The detail of a call whose draft received content after the call was found to save none. */
    static final String DRAFT_CONTENT = "draft: content written during the call";

    /** The detail of a key of a numbered kind that is no draft of a new entry and names no entry. */
    static final String NO_ENTRY = "key: names no entry of the kind";

    /** The detail of the revision of a document or entry the tip does not hold. */
    static final String NOT_ON_TIP = "key: the branch holds no such document";

    private static final int COMMIT_ID_LENGTH = 40;

    private final DocumentUnits workflow;
    private final VersionHistory history;
    private final CloneReader clone;
    private final DocumentLayout layout;
    private final boolean numbered;
    private final boolean generated;
    private final Set<String> stageParts;

    /**
     * Creates the rules of a kind.
     *
     * @param workflow  the unit of the kind
     * @param stages    the stages of the kind, whose parts the library writes into
     * @param history   the commits of a document since its last version
     * @param clone     the reader of the writer's bare clone
     * @param layout    the layout of the kind
     * @param numbered  whether the kind is numbered, so its entries share a branch
     * @param generated whether the kind generates the output file, which is then no content ({@link ContentChange})
     */
    TransitionGuards(DocumentUnits workflow, List<Stage> stages, VersionHistory history, CloneReader clone,
            DocumentLayout layout, boolean numbered, boolean generated) {
        this.workflow = workflow;
        this.history = history;
        this.clone = clone;
        this.layout = layout;
        this.numbered = numbered;
        this.generated = generated;
        this.stageParts = stages.stream().map(Stage::part).collect(Collectors.toUnmodifiableSet());
    }

    /**
     * What {@link ContentChange} compares in the directory of a document or entry of the kind.
     *
     * @param directory the directory
     * @return the directory with the files of it the library writes into
     */
    ContentChange.Scope scope(String directory) {
        return new ContentChange.Scope(directory, directory + "/" + DocumentLayout.DOCUMENT_FILE, generated,
                stageParts);
    }

    /**
     * A refusal of a rule.
     *
     * @param outcome the outcome
     * @param detail  the detail, naming the rule only
     */
    record Refused(FormsResult.Outcome outcome, String detail) {

        /** The refusal as a result of another type. */
        <T> FormsResult<T> result() {
            return new FormsResult<>(outcome, null, detail);
        }
    }

    /**
     * The rules for the save of one call.
     *
     * @param call the transition or stage operation
     * @return the rules, bound to the call
     */
    OfCall of(TransitionCall call) {
        return new OfCall(call, this);
    }

    /**
     * The rules that hold for the commit a call saves, with the call: what the step of its save asks on every
     * attempt.
     *
     * @param call   the transition or stage operation
     * @param guards the rules of the kind
     */
    record OfCall(TransitionCall call, TransitionGuards guards) {

        /** The transition of the call, for a stage operation its self-loop. */
        Transition transition() {
            return call.transition();
        }

        /** {@link OwnFiles#attempt} for an attempt of the save: a change outside the directory is refused. */
        Optional<Refused> foreign(SaveStep.Attempt attempt, String directory) {
            return OwnFiles.attempt(attempt, directory);
        }

        /**
         * The refusal of a call whose transition does not start in the state a document is in.
         *
         * @return {@link FormsOutcome#TRANSITION_REFUSED} with {@link DocumentTransitions#NOT_IN_CURRENT_STATE}
         */
        Refused elsewhere() {
            return new Refused(FormsOutcome.TRANSITION_REFUSED, DocumentTransitions.NOT_IN_CURRENT_STATE);
        }

        /**
         * Refuses a call whose transition does not leave the state a document is in.
         *
         * @param state the state on the tip of an attempt
         * @return {@link #elsewhere()}, or empty when the transition leaves that state
         */
        Optional<Refused> notIn(String state) {
            return transition().from().equals(state) ? Optional.empty() : Optional.of(elsewhere());
        }

        /** Whether the transition of the call has the mechanism {@code finalize}. */
        boolean finalizes() {
            return transition().mechanism() == Mechanism.FINALIZE;
        }

        /** {@link TransitionGuards#notWritableIn(String)} for the state on the tip of an attempt. */
        Optional<Refused> notWritableIn(String state) {
            return guards.notWritableIn(state);
        }

        /** {@link TransitionGuards#contentOfFinalized(String)} for the state on the tip of an attempt. */
        Optional<Refused> contentOfFinalized(String state) {
            return guards.contentOfFinalized(state);
        }

        /**
         * Refuses the repeat of a call whose former save recorded another operation (GDR-FORMS-9): the commit of
         * that save names its operation in a trailer ({@link TransitionCall#operationTrailer()}), and a call of
         * another transition or stage operation is no repeat of it.
         *
         * @param commitId the full id of the commit of the former save
         * @return the refusal, since the entry is not in the state the transition starts in, that of a clone that
         *         cannot be read, or empty for the operation of the call
         */
        Optional<Refused> notRepeated(String commitId) {
            Trailer operation = call.operationTrailer();
            try {
                return guards.clone.trailerValues(commitId, operation.key()).contains(operation.value())
                        ? Optional.empty()
                        : Optional.of(elsewhere());
            } catch (ReadFailure e) {
                return Optional.of(readFailed(e));
            }
        }

        /**
         * Refuses a repeat that would write or delete a file of its entry which somebody changed since the former
         * save (GDR-FORMS-9): the expected blob ids of the call name the paths of the draft, which the branch never
         * holds, so the store compares nothing for the entry.
         *
         * @param commitId  the full id of the commit of the former save
         * @param attempt   the attempt of the save
         * @param directory the directory of the entry
         * @param paths     the paths of the entry the repeat writes or deletes
         * @return the passed-on {@link GitOutcome#CONFLICT} when the tip of the attempt holds one of the paths with
         *         another blob than that commit, or with none; the refusal of a clone that cannot be read; else
         *         empty. The blob ids are compared, and no file is read.
         * @throws java.io.UncheckedIOException if the store's view cannot read a tree of the tip, which ends the
         *                                      save as the passed-on {@link GitOutcome#FAILED}
         */
        Optional<Refused> changedSince(String commitId, SaveStep.Attempt attempt, String directory,
                Collection<String> paths) {
            try {
                Map<String, String> former = guards.clone.savedCommit(commitId).blobIds(directory);
                Map<String, String> held = attempt.tipBlobIds(directory);
                boolean changed = paths.stream().anyMatch(path -> !Objects.equals(former.get(path), held.get(path)));
                return changed
                        ? Optional.of(new Refused(
                        new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.CONFLICT)), ENTRY_CHANGED))
                        : Optional.empty();
            } catch (ReadFailure e) {
                return Optional.of(readFailed(e));
            }
        }

        /** {@link TransitionGuards#attempt(TransitionCall, SaveStep.Attempt, String, AttemptWrite, boolean)}. */
        FormsResult<AttemptWrite> attempt(SaveStep.Attempt attempt, String directory, AttemptWrite content,
                boolean repeated) {
            return guards.attempt(call, attempt, directory, content, repeated);
        }
    }

    /**
     * The state no call writes a document or entry in: one the workflow does not declare, then a frozen one.
     *
     * @param state the state of the document or entry on the tip
     * @return the refusal of {@link #notDeclared(String)} or of {@link #frozenIn(String)}, else empty
     */
    Optional<Refused> notWritableIn(String state) {
        return notDeclared(state).or(() -> frozenIn(state));
    }

    /**
     * The state the workflow does not declare. A status the unit has no place for is refused where it is read
     * ({@link DocumentStatus}), with the same outcome and detail. The workflow answers neither a frozen mark nor a
     * right for such a name, so a
     * write would pass the rules the state had: no transition, stage operation or attached file changes the document.
     *
     * @param state the state of the document or entry on the tip
     * @return the passed-on {@link StoreOutcome#MALFORMED} with {@value #UNDECLARED}, which names no state, for a
     *         name the workflow does not have, else empty
     */
    Optional<Refused> notDeclared(String state) {
        return workflow.states().contains(state) ? Optional.empty()
                : Optional.of(new Refused(new FormsResult.PassedOn(StoreOutcome.MALFORMED), UNDECLARED));
    }

    /**
     * The frozen state (GDR-FORMS-17).
     *
     * @param state the state of the document or entry on the tip
     * @return {@link FormsOutcome#DOCUMENT_FROZEN} for a state marked {@code frozen}, else empty
     */
    Optional<Refused> frozenIn(String state) {
        return workflow.isFrozen(state) ? Optional.of(new Refused(FormsOutcome.DOCUMENT_FROZEN, FROZEN))
                : Optional.empty();
    }

    /**
     * The stage operation on a finalized document that {@code save} reopens (GDR-FORMS-18): such an
     * operation would save a finalized document and leave it finalized, so it waits until the document is reopened.
     *
     * @param state the current state of the document
     * @return {@link FormsOutcome#TRANSITION_REFUSED} for a finalized state the transition {@code save}
     *         reopens, else empty
     */
    Optional<Refused> finalizedBeforeReopening(String state) {
        return workflow.save(state).filter(workflow::reopens).isPresent()
                ? Optional.of(new Refused(FormsOutcome.TRANSITION_REFUSED, TransitionOutcomes.STAGE_AFTER_REOPENING))
                : Optional.empty();
    }

    /**
     * Whether only the transition {@code save} changes the content of a finalized document a transition leaves
     * (GDR-FORMS-18): {@code save} reopens the document, and the transition is another one. A transition the conditions
     * of the review decide is left to them, since changed content has no approvals ({@link #reviewed}).
     *
     * @param transition a transition of the unit
     * @return whether a save of the transition takes no changed content; an {@code intermediate-save} saves none, it
     *         writes the draft only
     */
    boolean contentWaitsForReopening(Transition transition) {
        return !workflow.reopens(transition) && !workflow.asksReview(transition)
                && workflow.save(transition.from()).filter(workflow::reopens).isPresent();
    }

    /**
     * The refusal of changed content for a document or entry in a state, whichever transition brought it there
     * (GDR-FORMS-18): a repeat after a lost answer names the transition that entered the state, not one that leaves it.
     *
     * @param state the state of the document or entry on the tip
     * @return {@link #contentAfterReopening()} for a finalized state the transition {@code save} reopens,
     *         {@link FormsOutcome#TRANSITION_REFUSED} with {@value DocumentTransitions#NO_SAVE} for a finalized one
     *         without that transition, else empty
     */
    Optional<Refused> contentOfFinalized(String state) {
        if (!workflow.isFinalized(state)) {
            return Optional.empty();
        }
        return Optional.of(workflow.save(state).isPresent() ? contentAfterReopening()
                : new Refused(FormsOutcome.TRANSITION_REFUSED, DocumentTransitions.NO_SAVE));
    }

    /**
     * The refusal of changed content by {@link #contentWaitsForReopening}.
     *
     * @return {@link FormsOutcome#TRANSITION_REFUSED} with {@value DocumentTransitions#CONTENT_AFTER_REOPENING}
     */
    static Refused contentAfterReopening() {
        return new Refused(FormsOutcome.TRANSITION_REFUSED, DocumentTransitions.CONTENT_AFTER_REOPENING);
    }

    /**
     * The form of what a call names as reviewed (GDR-FORMS-19) and of a verdict (GDR-FORMS-20).
     *
     * @param change     the revision, the commit and the note of the call, each of which may be absent
     * @param transition the transition
     * @return the passed-on {@link StoreOutcome#MALFORMED} for a revision or a commit id of another form, for
     *         either passed to a transition on {@code intermediate-save}, which writes no commit, for a verdict that
     *         names neither, and for a note of another transition or of another form; else empty
     */
    Optional<Refused> reviewedForm(Change change, Transition transition) {
        @Nullable String revision = change.reviewedRevision();
        @Nullable String commit = change.reviewedCommitId();
        @Nullable String note = change.note();
        boolean verdict = workflow.verdict(transition).isPresent();
        var malformed = new FormsResult.PassedOn(StoreOutcome.MALFORMED);
        if (revision != null && !ContentRevision.isRevision(revision)) {
            return Optional.of(new Refused(malformed, NOT_A_REVISION));
        }
        if (commit != null && !isCommitId(commit)) {
            return Optional.of(new Refused(malformed, NOT_A_COMMIT_ID));
        }
        if (change.namesReview() && transition.mechanism() == Mechanism.INTERMEDIATE_SAVE) {
            return Optional.of(new Refused(malformed, NOT_REVIEWABLE));
        }
        if (verdict && !change.namesReview()) {
            return Optional.of(new Refused(malformed, VERDICT_UNNAMED));
        }
        if (note != null && !verdict) {
            return Optional.of(new Refused(malformed, NOTE_OF_NO_VERDICT));
        }
        return note == null || ReviewRecords.isNote(note) ? Optional.empty()
                : Optional.of(new Refused(malformed, NOT_A_NOTE));
    }

    /**
     * Whether a text has the form of a full commit id: 40 hexadecimal digits in lower case.
     *
     * @param text the text
     * @return whether it has that form
     */
    static boolean isCommitId(String text) {
        return text.length() == COMMIT_ID_LENGTH && isLowerCaseHex(text);
    }

    /**
     * Whether a text holds hexadecimal digits in lower case only.
     *
     * @param text the text
     * @return whether it holds no other character
     */
    static boolean isLowerCaseHex(String text) {
        return text.chars().allMatch(TransitionGuards::isHexDigit);
    }

    private static boolean isHexDigit(int character) {
        return character >= '0' && character <= '9' || character >= 'a' && character <= 'f';
    }

    /**
     * The key of a numbered kind that names no entry (GDR-FORMS-9). A new entry is saved under the ULID of its draft
     * and receives its number from the counter; a key that is no ULID names an entry that exists, so one whose
     * directory neither the tip of the collection branch nor {@code main} holds is refused: a save under it would
     * create an entry beside the counter, with a number the counter gives out again or with no number at all.
     *
     * @param key   the key of the call
     * @param onTip whether the tip of the collection branch holds a file of the directory of the key
     * @return the passed-on {@link GitOutcome#NOT_FOUND} with {@value #NO_ENTRY}, which names no key; empty for a
     *         per-document kind, for the ULID of a draft and for an entry the tip or {@code main} holds
     * @throws ReadFailure for an I/O failure while reading {@code main}
     */
    Optional<Refused> unknownEntry(DocumentKey key, boolean onTip) {
        if (!numbered || onTip || Ulid.isValid(key.id())) {
            return Optional.empty();
        }
        FormsResult<String> directory = layout.directory(key.id());
        if (directory.isOk()
                && clone.isDirectory(StoreReferences.MAIN, Objects.requireNonNull(directory.value()))) {
            return Optional.empty();
        }
        return Optional.of(new Refused(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)),
                NO_ENTRY));
    }

    /**
     * The rules of one attempt of a save, applied once its file is merged: first that it writes no content its
     * transition does not take ({@link #contentWaitsForReopening}) or its call was found to have none of, then that
     * the key names an entry ({@link #unknownEntry}), on every attempt, then the named review, then the step of the
     * engine, whose conditions read the review on the tip of the attempt.
     *
     * @param call      the transition or stage operation
     * @param attempt   the attempt
     * @param directory the directory of the document or entry the attempt writes
     * @param content   what the attempt read, with the content of its {@value DocumentLayout#DOCUMENT_FILE} as the
     *                  step writes it
     * @param repeated  whether the call repeats a former save that advanced the status: the state then stays
     * @return {@link FormsOutcome#OK} with the content, its status set, or the refusal of the first rule the attempt
     *         breaks
     */
    FormsResult<AttemptWrite> attempt(TransitionCall call, SaveStep.Attempt attempt, String directory,
            AttemptWrite content, boolean repeated) {
        boolean changed = ContentChange.of(attempt, content.document(), scope(directory));
        if (changed && contentWaitsForReopening(call.transition())) {
            return contentAfterReopening().result();
        }
        if (changed && call.contentUnchecked()) {
            return new Refused(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.CONFLICT)), DRAFT_CONTENT)
                    .result();
        }
        Change change = call.change();
        @Nullable String tip = attempt.tip();
        try {
            Optional<Refused> unknown = unknownEntry(call.key(), !attempt.tipBlobIds(directory).isEmpty());
            if (unknown.isPresent()) {
                return unknown.get().result();
            }
            if (change.namesReview()) {
                if (changed) {
                    return new Refused(FormsOutcome.CHANGED_SINCE_REVIEW, OWN_CONTENT).result();
                }
                if (tip == null || !holdsReviewed(call.key(), change, tip)) {
                    return changedSinceReview(change).result();
                }
            }
            return advance(call, attempt, directory, content, new Attempted(changed, repeated));
        } catch (ReadFailure e) {
            return readFailed(e).result();
        }
    }

    /**
     * What an attempt is.
     *
     * @param changed  whether it writes changed content
     * @param repeated whether it repeats a former save
     */
    private record Attempted(boolean changed, boolean repeated) {
    }

    /**
     * Advances the status of an attempt, keeps the list of the persons who saved content since the last version and
     * writes the record of a verdict (GDR-FORMS-20). The list starts anew with the first content that is saved after
     * a version, and when a document is reopened. A finalize whose version was never made does not end the list, since
     * the saves before it are in no version yet.
     */
    private FormsResult<AttemptWrite> advance(TransitionCall call, SaveStep.Attempt attempt, String directory,
            AttemptWrite content, Attempted attempted) {
        Transition transition = call.transition();
        boolean operation = call.stageOperation() != null || attempted.repeated();
        boolean reopened = !operation && workflow.leavesFinalized(transition);
        boolean anew = (reopened || attempted.changed()) && !attempted.repeated()
                && startsAnew(call.key(), directory, attempt.tip());
        Set<String> editors = new LinkedHashSet<>(anew ? List.of() : content.editors());
        if (attempted.changed()) {
            editors.add(call.pseudonym());
        }
        FormsResult<ReviewUnit.Subject> subject = subject(call.key(), attempt, directory,
                new Performer(call.pseudonym(), List.copyOf(editors), attempted.changed()),
                !operation && workflow.asksReview(transition));
        if (!subject.isOk()) {
            return new FormsResult<>(subject.outcome(), null, subject.detail());
        }
        ReviewUnit.Subject read = Objects.requireNonNull(subject.value());
        FormsResult<AttemptWrite> advanced = content.advance(operation ? null : transition.id(), call.at(), read,
                DocumentStatus.inDirectory(directory));
        if (!advanced.isOk()) {
            return advanced;
        }
        if (reopened) {
            attempt.tipBlobIds(ReviewRecords.inDirectory(directory)).keySet().stream()
                    .filter(path -> anew || approves(attempt, path, directory))
                    .forEach(path -> content.edit(new GitTreeEdit.Delete(path)));
        }
        if (!operation) {
            workflow.verdict(transition).ifPresent(verdict -> content.edit(new GitTreeEdit.Put(
                    ReviewRecords.path(directory, call.recordId()),
                    ReviewRecords.encode(new ReviewRecord(call.recordId(), call.pseudonym(), call.at(), verdict,
                            call.change().note(), Objects.requireNonNull(read.revision(), "a reviewed document"))))));
        }
        return advanced;
    }

    /**
     * Whether a file is the record of an approval. A reopening deletes these always, so that the next version needs
     * approvals of its own. The other records it deletes only when no content was saved since the last version: a
     * request for changes that is in no version yet stays, since {@link VerifyFourEyes} reports one that was removed.
     * A file that is no record stays too, and stops no way back to editing.
     */
    private static boolean approves(SaveStep.Attempt attempt, String path, String directory) {
        @Nullable ReviewRecord held = ReviewRecords.at(attempt, path, directory).value();
        return held != null && held.verdict() == ReviewRecord.Verdict.APPROVAL;
    }

    /** Whether no commit since the last version of a document or entry changed its content. */
    private boolean startsAnew(DocumentKey key, String directory, @Nullable String tip) {
        return history.since(key, directory, tip).stream()
                .noneMatch(saved -> changesContent(directory, saved.commitId()));
    }

    /**
     * Who performs a transition.
     *
     * @param pseudonym the pseudonym of the performer
     * @param editors   the persons who saved content since the last version, the performer of a content save included
     * @param changed   whether the call saves changed content
     */
    private record Performer(String pseudonym, List<String> editors, boolean changed) {
    }

    /**
     * What the conditions of the review read on a tip.
     *
     * @param asked whether the call is one the conditions decide; for any other no record and no revision is read, so a
     *              record that cannot be read stops no save and no way back to editing
     */
    private FormsResult<ReviewUnit.Subject> subject(DocumentKey key, SaveStep.Attempt files, String directory,
            Performer performer, boolean asked) {
        @Nullable String tip = files.tip();
        if (!asked || tip == null) {
            return FormsResult.ok(new ReviewUnit.Subject(performer.pseudonym(), performer.editors(), List.of(), null,
                    performer.changed()));
        }
        FormsResult<List<ReviewRecord>> records = ReviewRecords.read(files, directory);
        return records.isOk()
                ? FormsResult.ok(new ReviewUnit.Subject(performer.pseudonym(), performer.editors(),
                Objects.requireNonNull(records.value()), revisionAt(key, tip).orElse(null), performer.changed()))
                : new FormsResult<>(records.outcome(), null, records.detail());
    }

    /**
     * Holds a transition against the conditions of the review on a commit of the clone (GDR-FORMS-20), before anything
     * is written: the step of the engine asks them again on every attempt.
     *
     * @param transition the transition
     * @param pseudonym  the pseudonym of the performer
     * @param key        the document or entry
     * @param tip        the full id of the commit, or {@code null} for an absent branch
     * @return {@link FormsOutcome#OK} with the refusal, empty for a transition the review lets pass; the passed-on
     *         {@link StoreOutcome#MALFORMED} for a status or a record that cannot be read
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    FormsResult<Optional<ReviewUnit.Refusal>> reviewed(Transition transition, String pseudonym, DocumentKey key,
            @Nullable String tip) {
        if (!workflow.asksReview(transition) || tip == null) {
            return FormsResult.ok(Optional.empty());
        }
        String directory = directory(key);
        SaveStep.Attempt files = clone.savedCommit(tip);
        String statusPath = DocumentStatus.inDirectory(directory);
        FormsResult<DocumentStatus.Held> status = DocumentStatus.of(files.tipContent(statusPath), statusPath,
                workflow);
        if (!status.isOk()) {
            return new FormsResult<>(status.outcome(), null, status.detail());
        }
        FormsResult<ReviewUnit.Subject> subject = subject(key, files, directory,
                new Performer(pseudonym, Objects.requireNonNull(status.value()).editors(), false), true);
        return subject.isOk()
                ? FormsResult.ok(workflow.refused(transition, Objects.requireNonNull(subject.value()), Instant.now()))
                : new FormsResult<>(subject.outcome(), null, subject.detail());
    }

    /**
     * {@link #reviewed} as a rule of a call.
     *
     * @return the refusal of a condition or of a file that cannot be read, else empty
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    Optional<Refused> unreviewed(Transition transition, String pseudonym, DocumentKey key, @Nullable String tip) {
        FormsResult<Optional<ReviewUnit.Refusal>> read = reviewed(transition, pseudonym, key, tip);
        return read.isOk() ? Objects.requireNonNull(read.value()).map(ReviewUnit.Refusal::refused)
                : Optional.of(new Refused(read.outcome(), Objects.requireNonNull(read.detail())));
    }

    /**
     * The verdicts on a document or entry at a commit ({@link ReviewRecords#read}).
     *
     * @param key      the document or entry
     * @param commitId the full id of a commit the clone holds
     * @return the records, or the refusal of a file that is none
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    FormsResult<List<ReviewRecord>> records(DocumentKey key, String commitId) {
        return ReviewRecords.read(clone.savedCommit(commitId), directory(key));
    }

    /**
     * Whether a tip holds what a reviewer saw (GDR-FORMS-19): the document or entry is there at the named revision,
     * and a named commit lies in the history of the tip and holds the revision of the tip. What the library writes
     * itself changes no revision, so a commit that changes nothing else leaves the review valid, as the save of
     * another entry does on the shared branch of a numbered kind.
     *
     * @param key    the document or entry
     * @param change the revision and the commit the call names, at least one of them
     * @param tip    the full id of the tip
     * @return whether the tip holds the reviewed content
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    private boolean holdsReviewed(DocumentKey key, Change change, String tip) {
        Optional<String> held = revisionAt(key, tip);
        @Nullable String revision = change.reviewedRevision();
        if (held.isEmpty() || revision != null && !revision.equals(held.get())) {
            return false;
        }
        @Nullable String commit = change.reviewedCommitId();
        return commit == null || clone.holdsCommit(commit) && clone.contains(tip, commit)
                && held.equals(revisionAt(key, commit));
    }

    private static Refused changedSinceReview(Change change) {
        return new Refused(FormsOutcome.CHANGED_SINCE_REVIEW,
                change.reviewedRevision() == null ? TIP_MOVED : OTHER_REVISION);
    }

    /**
     * Whether the clone shows that a branch moved on from what a reviewer saw: the reviewed commit is in the history
     * of the tip and the tip no longer holds the reviewed content. A call that names no commit, and a clone that does
     * not hold the commit or whose tip is behind it, decide nothing: the clone may be behind the remote, and the save
     * then decides against the tip it commits on.
     *
     * @param key    the document or entry
     * @param change the revision and the commit the call names, each of which may be absent
     * @param tip    the full id of the tip of the clone, or {@code null} for an absent branch
     * @return {@link FormsOutcome#CHANGED_SINCE_REVIEW} when the clone shows the move, else empty
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    Optional<Refused> movedOn(DocumentKey key, Change change, @Nullable String tip) {
        @Nullable String commit = change.reviewedCommitId();
        boolean moved = commit != null && tip != null && clone.holdsCommit(commit) && clone.contains(tip, commit)
                && !holdsReviewed(key, change, tip);
        return moved ? Optional.of(changedSinceReview(change)) : Optional.empty();
    }

    /**
     * Whether the clone decides the conditions of the review for a call: it names nothing, or the clone holds what it
     * names. A clone at another revision may be behind the remote, so it refuses nobody for the verdicts it holds; the
     * save compares the revision first and then decides on the tip it commits on.
     *
     * @param key    the document or entry
     * @param change the revision and the commit the call names, each of which may be absent
     * @param tip    the full id of the tip of the clone, or {@code null} for an absent branch
     * @return whether the conditions are read from the clone
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    boolean decides(DocumentKey key, Change change, @Nullable String tip) {
        return !change.namesReview() || tip != null && holdsReviewed(key, change, tip);
    }

    /**
     * Whether a resumed finalize finalizes what a reviewer saw (GDR-FORMS-19): the commit that entered the state was
     * saved onto the reviewed content and changed none of it ({@link ContentChange}), as the save of a finalize that
     * follows a review does and the save of one without may not, and the tip holds the revision of that commit.
     *
     * @param key      the document or entry
     * @param change   the revision and the commit the call names, each of which may be absent
     * @param entering the full id of the commit that entered the state the finalize leads to
     * @param tip      the full id of the tip the resumed finalize is pinned to
     * @return {@link FormsOutcome#CHANGED_SINCE_REVIEW} when it does not, else empty, also for a call that names
     *         neither
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    Optional<Refused> resumesReviewed(DocumentKey key, Change change, String entering, String tip) {
        if (!change.namesReview()) {
            return Optional.empty();
        }
        Optional<String> saved = clone.firstParent(entering);
        boolean held = saved.isPresent() && holdsReviewed(key, change, saved.get())
                && !changesContent(directory(key), entering)
                && (entering.equals(tip) || revisionAt(key, entering).equals(revisionAt(key, tip)));
        return held ? Optional.empty() : Optional.of(changedSinceReview(change));
    }

    /**
     * Whether a commit changed the content of a directory against its first parent ({@link ContentChange}); a root
     * commit is compared with a directory without files.
     */
    boolean changesContent(String directory, String commitId) {
        ContentChange.Side before = clone.firstParent(commitId).map(clone::savedCommit)
                .map(parent -> ContentChange.Side.of(parent, directory)).orElse(ContentChange.Side.EMPTY);
        return ContentChange.between(before, ContentChange.Side.of(clone.savedCommit(commitId), directory),
                scope(directory));
    }

    /**
     * The revision of a document or entry at a commit ({@link ContentRevision}).
     *
     * @param key      the document or entry
     * @param commitId the full id of a commit the clone holds
     * @return the revision, empty for a commit that does not hold the document or entry
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    Optional<String> revisionAt(DocumentKey key, String commitId) {
        String directory = directory(key);
        var side = ContentChange.Side.of(clone.savedCommit(commitId), directory);
        ContentChange.Scope scope = scope(directory);
        return side.blobIds().containsKey(scope.documentPath()) ? Optional.of(ContentRevision.of(side, scope))
                : Optional.empty();
    }

    /**
     * The refusal of an I/O failure while reading the clone.
     *
     * @param failure the failure
     * @return the passed-on {@link GitOutcome#FAILED}, its detail naming the kind of failure only
     */
    static Refused readFailed(ReadFailure failure) {
        return new Refused(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.FAILED)),
                "read: " + failure.getCause().getClass().getSimpleName());
    }

    private String directory(DocumentKey key) {
        return Objects.requireNonNull(layout.directory(key.id()).value(), "a key holds a valid name segment");
    }
}
