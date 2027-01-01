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

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.forms.CloneReader.ReadFailure;
import de.cuioss.git.document.forms.DocumentTransitions.Change;
import de.cuioss.git.document.forms.VersionHistory.Saved;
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
 * (GDR-FORMS-17), the reviewed revision (GDR-FORMS-19), the persons a performer must differ from (GDR-FORMS-20) and the
 * right to save changed content (GDR-FORMS-5). {@link TransitionRunner} applies them to the clone before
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

    /** The detail of a transition whose performer the rule {@code distinct-from} names. */
    static final String SAME_PERSON = "distinct-from: the performer wrote a commit the transition names";

    /** The detail of a transition a {@code distinct-from} lists whose save wrote no commit. */
    static final String NOT_RECORDED =
            "distinct-from: the save changed nothing, so it records no performer";

    /** The detail of a transition distinct from the editors that would save content of its own. */
    static final String EDITOR_CONTENT = "distinct-from: the call saves content of its own";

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

        /**
         * Sets the status an attempt writes ({@link AttemptWrite#advance}): advanced by the transition of the call, at
         * the time of the call, or as it is for a stage operation, which is no transition.
         *
         * @param content what the attempt read
         * @return {@link FormsOutcome#OK} with the content, or the refusal of the engine
         */
        FormsResult<AttemptWrite> advance(AttemptWrite content) {
            return content.advance(call.stageOperation() != null ? null : transition().id(), call.at());
        }

        /** Whether the transition of the call has the mechanism {@code finalize}. */
        boolean finalizes() {
            return transition().mechanism() == Mechanism.FINALIZE;
        }

        /** {@link TransitionGuards#notWritableIn(String)} for the state on the tip of an attempt. */
        Optional<Refused> notWritableIn(String state) {
            return guards.notWritableIn(state);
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

        /** {@link TransitionGuards#attempt(TransitionCall, SaveStep.Attempt, String, byte[])} for the call. */
        Optional<Refused> attempt(SaveStep.Attempt attempt, String directory, byte[] written) {
            return guards.attempt(call, attempt, directory, written);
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
     * The stage operation on a finalized document of a workflow with {@code reopen-on-save} (GDR-FORMS-18): such an
     * operation would save a finalized document and leave it finalized, so it waits until the document is reopened.
     *
     * @param state the current state of the document
     * @return {@link FormsOutcome#TRANSITION_REFUSED} for a finalized state of a workflow with the option, else empty
     */
    Optional<Refused> finalizedBeforeReopening(String state) {
        return workflow.reopenOnSave().isPresent() && workflow.isFinalized(state)
                ? Optional.of(new Refused(FormsOutcome.TRANSITION_REFUSED, TransitionOutcomes.STAGE_AFTER_REOPENING))
                : Optional.empty();
    }

    /**
     * The form of what a call names as reviewed (GDR-FORMS-19).
     *
     * @param change    the revision and the commit of the call, each of which may be absent
     * @param mechanism the mechanism of the transition
     * @return the passed-on {@link StoreOutcome#MALFORMED} for a revision or a commit id of another form, and for
     *         either passed to a transition on {@code intermediate-save}, which writes no commit; else empty
     */
    static Optional<Refused> reviewedForm(Change change, Mechanism mechanism) {
        if (!change.namesReview()) {
            return Optional.empty();
        }
        @Nullable String revision = change.reviewedRevision();
        @Nullable String commit = change.reviewedCommitId();
        var malformed = new FormsResult.PassedOn(StoreOutcome.MALFORMED);
        if (revision != null && !ContentRevision.isRevision(revision)) {
            return Optional.of(new Refused(malformed, NOT_A_REVISION));
        }
        if (commit != null && !isCommitId(commit)) {
            return Optional.of(new Refused(malformed, NOT_A_COMMIT_ID));
        }
        return mechanism == Mechanism.INTERMEDIATE_SAVE ? Optional.of(new Refused(malformed, NOT_REVIEWABLE))
                : Optional.empty();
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
     * The rules of one attempt of a save, applied once its file is merged: first that the key names an entry
     * ({@link #unknownEntry}), on every attempt.
     *
     * @param call      the transition or stage operation
     * @param attempt   the attempt
     * @param directory the directory of the document or entry the attempt writes
     * @param written   the content of its {@value DocumentLayout#DOCUMENT_FILE} as the step writes it
     * @return the refusal of the first rule the attempt breaks, or empty
     */
    Optional<Refused> attempt(TransitionCall call, SaveStep.Attempt attempt, String directory, byte[] written) {
        boolean changed = ContentChange.of(attempt, written, scope(directory));
        if (changed && call.contentUnchecked()) {
            return Optional.of(new Refused(
                    new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.CONFLICT)), DRAFT_CONTENT));
        }
        Change change = call.change();
        @Nullable String tip = attempt.tip();
        try {
            Optional<Refused> unknown = unknownEntry(call.key(), !attempt.tipBlobIds(directory).isEmpty());
            if (unknown.isPresent()) {
                return unknown;
            }
            if (change.namesReview()) {
                if (changed) {
                    return Optional.of(new Refused(FormsOutcome.CHANGED_SINCE_REVIEW, OWN_CONTENT));
                }
                if (tip == null || !holdsReviewed(call.key(), change, tip)) {
                    return Optional.of(changedSinceReview(change));
                }
            }
            return samePerson(call.transition(), call.pseudonym(), call.key(), tip, changed);
        } catch (ReadFailure e) {
            return Optional.of(readFailed(e));
        }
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
    private boolean changesContent(String directory, String commitId) {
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
     * The persons the performer of a transition must differ from (GDR-FORMS-20, {@link Transition.Distinct}), read
     * from the commits of the document or entry since its last version ({@link VersionHistory}). A transition that
     * leaves a finalized state is performed right after the version that state made, so its commits are read since
     * the version before the highest one: the persons who wrote, submitted and finalized that version count.
     *
     * @param transition the performed transition
     * @param pseudonym  the pseudonym of the performer
     * @param key        the document or entry
     * @param tip        the full id of the tip the commits are read from, or {@code null} for an absent tip
     * @param changed    whether the call saves changed content, which makes its performer an editor
     * @return {@link FormsOutcome#SAME_PERSON} when the rule names the performer, else empty
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    Optional<Refused> samePerson(Transition transition, String pseudonym, DocumentKey key, @Nullable String tip,
            boolean changed) {
        Transition.Distinct distinct = transition.distinct();
        if (!distinct.declared()) {
            return Optional.empty();
        }
        if (distinct.editors() && changed) {
            return Optional.of(new Refused(FormsOutcome.SAME_PERSON, EDITOR_CONTENT));
        }
        String directory = directory(key);
        return names(transition, pseudonym, history.since(key, directory, tip, leavesVersion(transition)), directory)
                ? Optional.of(new Refused(FormsOutcome.SAME_PERSON, SAME_PERSON)) : Optional.empty();
    }

    /**
     * Whether a transition leaves a finalized state, so the rule {@code distinct-from} reads its commits since the
     * version before the highest one ({@link VersionHistory}).
     *
     * @param transition the transition
     * @return whether its {@code from} is a state marked {@code finalized}
     */
    boolean leavesVersion(Transition transition) {
        return workflow.isFinalized(transition.from());
    }

    /**
     * Whether a call must leave a commit that names its performer (GDR-FORMS-20): a transition on {@code save} that the
     * {@code distinct-from} of another one lists. The rule reads the performer from that commit, so a save that
     * changes nothing would be a performed transition the rule never sees. A stage operation is no transition, whatever
     * its name. A listed {@code finalize} is not held to it: its save writes a commit whenever it enters another
     * state.
     *
     * @param call the call
     * @return whether a save without a commit refuses the call
     */
    boolean mustBeRecorded(TransitionCall call) {
        Transition transition = call.transition();
        return call.stageOperation() == null && transition.mechanism() == Mechanism.SAVE
                && workflow.transitions().stream()
                .anyMatch(other -> other.distinct().transitions().contains(transition.id()));
    }

    /**
     * Whether the {@code distinct-from} of a transition names a person among commits (GDR-FORMS-20): the person is
     * the {@code Actor} of the one newest commit that carries any of the listed transition ids, or, with
     * {@value Transition.Distinct#EVERY_EDITOR}, of any commit that is no save of the transition itself. A commit that
     * carries the id of the transition itself is such a save, of an earlier call of it, as the unfinished finalize a
     * retry resumes, only while it changed no content against its first parent ({@link ContentChange}): with content
     * it is the commit of an editor like every other.
     *
     * @param transition the performed transition
     * @param pseudonym  the pseudonym of its performer
     * @param commits    the commits of the document or entry since its last version, newest first
     * @param directory  the directory of the document or entry
     * @return whether the rule names the performer
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    boolean names(Transition transition, String pseudonym, List<Saved> commits, String directory) {
        return names(transition, pseudonym, commits, saved -> changesContent(directory, saved.commitId()));
    }

    /**
     * {@link #names(Transition, String, List, String)} for a caller that asks about the same commits several times,
     * as a check of a whole version does: whether a commit changed content is read once per commit.
     *
     * @param transition     the performed transition
     * @param pseudonym      the pseudonym of its performer
     * @param commits        the commits of the document or entry, newest first
     * @param directory      the directory of the document or entry
     * @param contentChanges whether a commit changed content, by its id, for the commits asked so far; it is added to
     * @return whether the rule names the performer
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    boolean names(Transition transition, String pseudonym, List<Saved> commits, String directory,
            Map<String, Boolean> contentChanges) {
        return names(transition, pseudonym, commits, saved -> contentChanges.computeIfAbsent(saved.commitId(),
                commitId -> changesContent(directory, commitId)));
    }

    private static boolean names(Transition transition, String pseudonym, List<Saved> commits,
            Predicate<Saved> changedContent) {
        Transition.Distinct distinct = transition.distinct();
        boolean named = commits.stream()
                .filter(saved -> saved.transitions().stream().anyMatch(distinct.transitions()::contains)).findFirst()
                .filter(saved -> saved.actors().contains(pseudonym)).isPresent();
        return named || distinct.editors() && commits.stream()
                .anyMatch(saved -> saved.actors().contains(pseudonym)
                        && (!saved.transitions().contains(transition.id()) || changedContent.test(saved)));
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
