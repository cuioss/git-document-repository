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
import java.util.function.Supplier;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.SaveReceipt;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;

/**
 * The per-attempt step of a transition on {@code save} or {@code finalize} (GDR-FORMS-2, GDR-FORMS-4, GDR-FORMS-5),
 * run by the store on every attempt of the save, the first and each re-application onto a new remote tip.
 * <p>
 * The step reads where the document or entry stands from its status on the tip the attempt commits on
 * ({@link DocumentStatus#read}: without a status it is in the initial state of the workflow) and refuses the attempt
 * when its state is not the {@code from} of the transition. It then advances the status by the transition, one step of
 * the workflow engine ({@link DocumentUnits#advance}), and returns the new status with its other edits; the status is
 * derived on every attempt from the tip of that attempt and never merged. A stage operation moves no state: the step
 * writes the status it read, as the unit sees it, so a document without a status gets the one of the initial state. Before that it refuses an attempt that
 * changes a file outside the directory
 * of the document or entry ({@link OwnFiles}, GDR-FORMS-22). It writes the file of the document as the merge of {@link StateMerge}: the file on the tip,
 * with the value of the draft for every top-level key the draft changed against the file it started from, the base read
 * on every attempt; so a transition that changes only
 * the state writes the tip's content and never restores an untouched field from the draft's copy.
 * The merge is computed per attempt, so a re-applied attempt on a new tip merges again. The step then joins the data
 * with its parts, validates them without {@code required}, checks every link field of the data through {@link LinkTargets}
 * (GDR-FORMS-8), and checks {@code required} when the transition leaves the initial state or has the mechanism
 * {@code finalize}. A link field whose text is of neither link form, or whose target does not exist, refuses the
 * attempt as {@link ValidationResult.Invalid} with a {@link Violation} at the JSON Pointer of the field, the message
 * {@value #NO_SUCH_TARGET} for a missing target; the link text is data and appears in no detail or log. A resolution
 * that fails refuses the attempt with its outcome passed on. The links are checked on every attempt, so a re-applied
 * attempt sees the index as it is then. Data that, joined with their parts, are nested deeper than the nesting limit of
 * the data model refuse the attempt as the passed-on {@link StoreOutcome#MALFORMED} ({@link DocumentLayout#join}), so
 * the save ends with that result and never with a failure of the step.
 * <p>
 * After the link fields the step checks every person field of the valid data (GDR-FORMS-13), a value at a location a
 * schema declares {@code "format": "gdr-person"}, through the {@link PersonDirectory}. A value the data of the attempt's
 * tip holds in the same field, as {@link LinkFields#entered} counts it (the list indices of a field left open, and no
 * more often than the tip holds it), is held, not newly entered, and is not checked, so a person who left or was erased
 * does not block the next save of a document that names them. A newly entered value passes when the
 * directory answers {@link StoreOutcome#OK} with a {@link PersonEntry.Member}; a {@link PersonEntry.FormerMember}, a
 * {@link StoreOutcome#MALFORMED} pseudonym and the passed-on {@link GitOutcome#NOT_FOUND} of a pseudonym without entry
 * refuse the attempt as {@link ValidationResult.Invalid} with a {@link Violation} at the pointer of the field and the
 * message {@value #NOT_A_CURRENT_MEMBER}, which never carries the value; every other non-success, among them the
 * {@link StoreOutcome#UNAVAILABLE} of a directory that is not attached or is stale, refuses the attempt with its outcome
 * passed on. The fields are checked on every attempt and by {@link #check(Attempt)} and {@link #checkSaved(Attempt)},
 * whose tip is the saved commit, so every value it holds counts as held. The directory answers from memory, so the
 * check calls no remote service while the step holds the locks of the save. For a kind whose workflow declares stages
 * (GDR-FORMS-5) the step applies the {@link StageChecks} of the save against the tip of every attempt before the data
 * are validated: a {@code complete} or {@code reopen} writes the part of its stage as the attempt holds it, with the
 * draft's edits (the tip's part when the attempt holds none), with {@code gdr.completion} added or removed,
 * refused when the stage does not apply, is (not) completed, has an open predecessor
 * ({@link FormsOutcome#STAGES_OPEN}) or misses a mandatory field of its part; every save keeps the part and
 * the fragments of a stage completed on the tip unchanged and {@code gdr.completion} of every other stage as it is.
 * When the transition leaves the initial state or finalizes, an open applicable stage refuses it with
 * {@link FormsOutcome#STAGES_OPEN} naming the open stages, before {@code required}, which then keeps only the missing
 * fields of the document part and of the parts of the applicable stages (GDR-FORMS-2); the checks of a saved commit,
 * {@link #check(Attempt)} of an unchanged save and {@link #checkSaved(Attempt)} of a resumed finalize, apply the same
 * gate. On success it returns the edit of the file
 * and, for a kind with a template, the output regenerated from exactly these data and the fragments of the attempt:
 * the output ({@value DocumentLayout#OUTPUT_FILE} in the directory of the document or entry) is the
 * one file of the layout that is never merged, so stale or foreign content at its path is replaced by every save. On a
 * refusal it captures the outcome and the findings for {@link DocumentTransitions}, because a
 * {@link SaveStep.Refusal} carries no text; each attempt starts with a fresh capture, so a re-applied attempt never
 * reports the findings of an earlier one.
 * <p>
 * For a new entry of a numbered kind, whose key is the ULID of its draft, the step allocates the running number on
 * every attempt (GDR-FORMS-9): it reads the counter file of the attempt's tip ({@link CounterCodec}, an absent file
 * counting 0), takes the next number ({@link RunningNumbers#number(Numbering, long)}), writes the merged file as
 * {@value DocumentLayout#DOCUMENT_FILE} in the directory of that number, moves every other file of the directory of the
 * ULID key there by its blob id (parts, fragments, attached files), deletes the file of the ULID key, writes the
 * advanced counter and, with a template, the output of the number, all in the one save commit, and records the number
 * for {@link DocumentTransitions}. The commit
 * is pushed with the compare-and-swap lease of the collection branch, so of two creators that read the same counter one
 * loses the push, and its re-applied attempt reads the winner's counter and takes the next number. A counter that
 * cannot be read, is exhausted, needs more digits than the numbering has, or names an entry the tip already holds
 * refuses the attempt as the passed-on {@link StoreOutcome#MALFORMED}.
 * <p>
 * The step records whether the store ran it: a save whose draft changes nothing usually calls no step, and
 * {@link DocumentTransitions} then applies the same checks through {@link #check(Attempt)} to the saved commit before
 * it finalizes anything; a resumed finalize, which saves nothing, applies the finalize-time checks to its saved tip
 * through {@link #checkSaved(Attempt)}. A step serves one save and is called on the saving thread only.
 */
final class TransitionStep implements SaveStep {

    /** The message of the violation of a link field whose target does not exist (GDR-FORMS-8). */
    static final String NO_SUCH_TARGET = CatalogReferences.NO_SUCH_TARGET;

    /** The message of the violation of a newly entered person field that names no current member (GDR-FORMS-13). */
    static final String NOT_A_CURRENT_MEMBER = "person: not a current member";

    /** The rule of an allocation in a repository that is not the one its alias writes new documents to. */
    static final String NOT_CURRENT = ": the alias takes its new entries in another repository";

    /** The rule of an allocation in a repository whose running numbers are closed. */
    static final String CLOSED = ": closed, a later repository of the alias continues the numbers";

    /** The rule of a first allocation in a later repository of an alias that was given no earlier counter. */
    static final String NO_EARLIER = ": the alias has an earlier repository and the definition continues no counter";

    private static final String NAME_SEGMENT = "a key is a name segment";

    /** The outcome the directory passes on for a pseudonym without entry. */
    private static final StoreResult.Outcome NO_ENTRY = new StoreResult.PassedOn(GitOutcome.NOT_FOUND);

    /** The end of the detail of a refusal for a file a commit lacks. */
    private static final String MISSING_FILE = ": missing file";

    /** The detail of a refusal a catalog resolver passed on without one. */
    private static final String NO_DETAIL = "catalog: the resolver gave no detail";

    private final Transition transition;
    private final DocumentDefinition definition;
    private final FormSchema schema;
    private final SchemaValidator validator;
    private final YamlDocumentCodec codec;
    private final OutputCheck output;
    private final CatalogReferences references;
    private final PersonDirectory persons;
    private final String unit;
    private final String documentPath;
    private final Supplier<FormsResult<Map<String, @Nullable Object>>> base;
    private final @Nullable Allocation allocation;
    private final @Nullable StageChecks stageChecks;
    private final TransitionGuards.OfCall guarded;

    private @Nullable Captured captured;
    private @Nullable String allocated;
    private @Nullable String published;
    private boolean ran;
    private @Nullable String lastTip;
    private @Nullable SaveReceipt receipt;
    private @Nullable DocumentKey receiptKey;

    /**
     * Creates the step of one save.
     *
     * @param definition   the kind, whose id every attempt records and expects in the file (GDR-FORMS-15), its schema
     *                     and the unit of its workflow, by which the step advances the status
     * @param output       the output of the kind, which reads the data and regenerates the output
     * @param references   the check of the link fields against the resolution of their targets
     * @param persons      the person directory that decides about a newly entered person field
     * @param unit        the ULID of the document, the running number of the entry, or the ULID of the draft of a new
     *                     entry
     * @param documentPath the path of {@value DocumentLayout#DOCUMENT_FILE} of {@code unit}
     * @param base         reads the decoded file the draft started from, empty when there was none (see
     *                     {@link StateMerge}); asked on every attempt, within the save, which holds the lock of the
     *                     draft, so it belongs to the draft the save applies
     * @param allocation   the layout and numbering of a numbered kind when {@code unit} is the ULID of a new entry,
     *                     which receives its running number on every attempt; {@code null} otherwise
     * @param stageChecks  the stage checks of the save for a kind whose workflow declares stages, with the stage
     *                     operation of a {@code complete} or {@code reopen}; {@code null} for a kind without stages
     * @param guarded      the rules that hold for the commit the call saves, with the call
     */
    // package-private, built at one site: the values are the independent inputs of one save, and a holder for
    // them would only move the parameter list
    @SuppressWarnings("java:S107")
    TransitionStep(TransitionGuards.OfCall guarded, DocumentDefinition definition, OutputCheck output,
            CatalogReferences references, PersonDirectory persons, String unit, String documentPath,
            Supplier<FormsResult<Map<String, @Nullable Object>>> base, @Nullable Allocation allocation, @Nullable StageChecks stageChecks) {
        this.guarded = guarded;
        this.transition = guarded.transition();
        this.definition = definition;
        this.schema = definition.schema();
        this.validator = new SchemaValidator();
        this.codec = new YamlDocumentCodec(schema);
        this.output = output;
        this.references = references;
        this.persons = persons;
        this.unit = unit;
        this.documentPath = documentPath;
        this.base = base;
        this.allocation = allocation;
        this.stageChecks = stageChecks;
    }

    @Override
    public Outcome apply(Attempt attempt) {
        ran = true;
        lastTip = attempt.tip();
        // the edits of the attempt are the draft's alone here: the edits of this step are its result
        Optional<TransitionGuards.Refused> foreign = guarded.foreign(attempt, directory());
        if (foreign.isPresent()) {
            startAttempt();
            return refuse(foreign.get().outcome(), foreign.get().detail(), null);
        }
        return check(attempt);
    }

    /** Forgets what the last attempt captured, allocated and recorded. */
    private void startAttempt() {
        captured = null;
        allocated = null;
        published = null;
        recordKey(receiptKey);
    }

    /** The directory of the document or entry, for a new entry that of its ULID. */
    private String directory() {
        return Objects.requireNonNull(output.layout().directory(unit).value(), NAME_SEGMENT);
    }

    /**
     * Applies the checks of the step to a view of files, the attempt of a save or a saved commit: the status, the merge
     * of the file, the validation, {@code required} and the regenerated output. The repeat of the first save of a new
     * entry whose former save the remote took ({@link FormerEntry#of}) is checked as the entry that save created.
     *
     * @param saved the files; for a saved commit the tip and the produced tree are both that commit
     * @return the edits the step makes, or a refusal whose outcome and findings {@link #captured()} returns
     */
    Outcome check(Attempt saved) {
        startAttempt();
        @Nullable Allocation numbering = allocation;
        @Nullable FormerEntry entry = numbering == null ? null : FormerEntry.of(saved, numbering, directory(), unit);
        Attempt attempt = entry == null ? saved : entry.under(saved, directory());
        Optional<byte[]> tipContent = attempt.tipContent(documentPath);
        FormsResult<AttemptWrite> current = AttemptWrite.read(codec, attempt::tipContent, documentPath, definition);
        if (!current.isOk()) {
            return refuse(current.outcome(), Objects.requireNonNull(current.detail()), null);
        }
        AttemptWrite content = Objects.requireNonNull(current.value());
        // the former save of a repeat advanced the status of its entry: the repeat leaves the state
        @Nullable Outcome ended = entry == null ? notStarted(content) : endedRepeat(saved, entry, content.state());
        if (ended != null) {
            return ended;
        }
        FormsResult<byte[]> written = merged(tipContent, attempt.content(documentPath));
        if (!written.isOk()) {
            return refuse(written.outcome(), Objects.requireNonNull(written.detail()), null);
        }
        content.document(Objects.requireNonNull(written.value()));
        FormsResult<AttemptWrite> guard = guarded.attempt(attempt, directory(), content, entry != null);
        if (!guard.isOk()) {
            return refuse(guard.outcome(), Objects.requireNonNull(guard.detail()), null);
        }
        if (entry != null) {
            return intoEntry(saved, attempt, entry, content);
        }
        if (numbering != null) {
            return allocate(attempt, numbering, content);
        }
        @Nullable StageChecks checks = stageChecks;
        if (checks == null) {
            return checkedEdits(attempt, new Overlay(attempt, documentPath, content, null), content,
                    Destination.inPlace(unit, documentPath, List.of()), null);
        }
        return staged(attempt, checks, content);
    }

    /**
     * Continues an attempt of a document of a kind with stages (GDR-FORMS-5): reads the data of the tip, writes the part
     * of the stage of a {@code complete} or {@code reopen} as the attempt holds it, and checks the attempt against the
     * tip with the stage checks before the data are validated.
     */
    private Outcome staged(Attempt attempt, StageChecks checks, AttemptWrite content) {
        FormsResult<Map<String, @Nullable Object>> tip = checks.tipData(attempt);
        if (!tip.isOk()) {
            return refuse(tip.outcome(), Objects.requireNonNull(tip.detail()), null);
        }
        Map<String, @Nullable Object> tipData = Objects.requireNonNull(tip.value());
        FormsResult<Optional<GitTreeEdit.Put>> operated = checks.operate(tipData, attempt);
        if (!operated.isOk()) {
            return refuse(operated.outcome(), Objects.requireNonNull(operated.detail()), null);
        }
        GitTreeEdit.@Nullable Put part = Objects.requireNonNull(operated.value()).orElse(null);
        List<GitTreeEdit> further = part == null ? List.of() : List.of(part);
        return checkedEdits(attempt, new Overlay(attempt, documentPath, content, part), content,
                Destination.inPlace(unit, documentPath, further), new StagePass(checks, tipData, attempt));
    }

    /**
     * Applies the finalize-time checks to the saved state of a commit, for a resumed transition on {@code finalize}
     * (GDR-FORMS-5), whose finalize runs no save and so no step: the file of the document or entry the commit holds is
     * taken as it is, with no state read and no merge, since it already carries the {@code to} of the transition. Its
     * data, joined with their parts through the same {@link OutputCheck} data path as an attempt, are validated, their
     * link fields and person fields checked (every person field counting as held, since the tip is that commit),
     * {@code required} checked as for every transition on {@code finalize} (GDR-FORMS-2), and the
     * output regenerated, with the same refusal and findings, captured for {@link #captured()}, as an attempt of a save
     * of that commit. A missing file refuses as the passed-on {@link StoreOutcome#MALFORMED}. The returned edits are not
     * written.
     *
     * @param attempt the saved commit, its tip and its produced tree both that commit
     * @return the edits the checks compute, or a refusal whose outcome and findings {@link #captured()} returns
     */
    Outcome checkSaved(Attempt attempt) {
        captured = null;
        allocated = null;
        published = null;
        Optional<byte[]> content = attempt.content(documentPath);
        if (content.isEmpty()) {
            return refuse(new FormsResult.PassedOn(StoreOutcome.MALFORMED), documentPath + MISSING_FILE, null);
        }
        AttemptWrite saved = AttemptWrite.ofSaved(content.get());
        return checkedEdits(attempt, new Overlay(attempt, documentPath, saved, null), saved,
                Destination.inPlace(unit, documentPath, List.of()), null);
    }

    /**
     * Allocates the running number of a new entry on this attempt (GDR-FORMS-9): the counter of the attempt's tip, absent
     * read as 0 or as the counter an earlier repository of the alias reached (GDR-FORMS-24), advanced by one and
     * formatted; the merged file is written into the directory of that number, every other
     * file of the directory of the ULID draft key is moved there, the file of the ULID draft key is deleted, and the
     * advanced counter is written, all in the one save commit. A
     * re-applied attempt reads the counter of its new tip again. An attempt in a repository that takes no new entry of
     * its alias allocates nothing ({@link #reached}).
     */
    private Outcome allocate(Attempt attempt, Allocation numbering, AttemptWrite content) {
        String counterPath = numbering.layout().counter();
        FormsResult<Long> reached = reached(RunningNumbers.Tip.of(attempt), numbering);
        @Nullable Long read = reached.value();
        if (!reached.isOk() || read == null) {
            return refuse(reached.outcome(), Objects.requireNonNull(reached.detail()), null);
        }
        long counter = read;
        if (counter == Long.MAX_VALUE) {
            return refuse(new FormsResult.PassedOn(StoreOutcome.MALFORMED), counterPath + ": exhausted", null);
        }
        long next = counter + 1;
        FormsResult<String> number = RunningNumbers.number(numbering.numbering(), next);
        if (!number.isOk()) {
            return refuse(number.outcome(), Objects.requireNonNull(number.detail()), null);
        }
        String assigned = Objects.requireNonNull(number.value());
        DocumentLayout layout = numbering.layout();
        String directory = Objects.requireNonNull(layout.directory(assigned).value(),
                "a running number is a name segment");
        if (!attempt.tipBlobIds(directory).isEmpty()) {
            return refuse(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                    counterPath + RunningNumbers.BEHIND_ENTRIES, null);
        }
        String draftDirectory = directory();
        List<GitTreeEdit> further = new ArrayList<>();
        further.add(new GitTreeEdit.Delete(documentPath));
        further.add(new GitTreeEdit.Put(counterPath, RunningNumbers.counterFile(next)));
        Map<String, String> moves = relocated(attempt, draftDirectory, directory, further);
        Outcome outcome = checkedEdits(attempt, new Overlay(attempt, documentPath, content, null), content,
                new Destination(unit, documentPath, assigned, directory + "/" + DocumentLayout.DOCUMENT_FILE, further,
                        moves),
                null);
        if (outcome instanceof Edits) {
            allocated = assigned;
            @Nullable DocumentKey key = receiptKey;
            if (key != null) {
                recordKey(new DocumentKey(key.collection(), assigned));
            }
        }
        return outcome;
    }

    /**
     * Starts the attempt of a call that is no repeat: the document must be in a state a call writes in and in the
     * one the transition leaves.
     *
     * @param content what the attempt read
     * @return the refusal, or {@code null} for an attempt that continues
     */
    private @Nullable Outcome notStarted(AttemptWrite content) {
        Optional<TransitionGuards.Refused> notWritable = guarded.notWritableIn(content.state());
        if (notWritable.isPresent()) {
            return refuse(notWritable.get().outcome(), notWritable.get().detail(), null);
        }
        Optional<TransitionGuards.Refused> elsewhere = guarded.notIn(content.state());
        if (elsewhere.isPresent()) {
            return refuse(elsewhere.get().outcome(), elsewhere.get().detail(), null);
        }
        return null;
    }

    /**
     * Ends the attempt of a repeat that cannot continue into the entry (GDR-FORMS-9). A former save that recorded
     * another operation than the one of this call is no first call of it: the call is refused, since the entry is
     * not in the state the transition starts in. An entry whose file somebody deleted since is refused as the
     * passed-on {@link StoreOutcome#MALFORMED}, and nothing is written. An entry in another state than the former
     * save gave it ends as
     * {@link #movedOn} says. An entry in a state no call writes in, as the frozen target of a {@code finalize},
     * takes no change of the draft: such a repeat is refused with the refusal of that state. One without a change
     * writes nothing, a regenerated output included, and is answered with the entry as the former save wrote it. An
     * entry in any other finalized state takes no change of the draft either ({@link
     * TransitionGuards#contentOfFinalized}); a repeat without one continues.
     *
     * @param saved   the attempt of the save
     * @param entry   the entry
     * @param current the state of the entry on the tip
     * @return what ends the attempt, a refusal or the edits of an attempt that writes nothing, or {@code null} for a
     *         repeat that continues into the entry
     */
    private @Nullable Outcome endedRepeat(Attempt saved, FormerEntry entry, String current) {
        Optional<TransitionGuards.Refused> another = guarded.notRepeated(entry.commitId());
        if (another.isPresent()) {
            return refuse(another.get().outcome(), another.get().detail(), null);
        }
        String entryFile = entry.directory() + "/" + DocumentLayout.DOCUMENT_FILE;
        if (saved.tipContent(entryFile).isEmpty()) {
            return refuse(new FormsResult.PassedOn(StoreOutcome.MALFORMED), entryFile + MISSING_FILE, null);
        }
        if (!transition.to().equals(current)) {
            return movedOn(saved, entry);
        }
        Optional<TransitionGuards.Refused> notWritable = guarded.notWritableIn(current);
        if (notWritable.isEmpty()) {
            return changesSince(saved) ? guarded.contentOfFinalized(current)
                    .map(refused -> refuse(refused.outcome(), refused.detail(), null)).orElse(null) : null;
        }
        if (changesSince(saved)) {
            return refuse(notWritable.get().outcome(), notWritable.get().detail(), null);
        }
        // nothing is written into such an entry, a regenerated output included: the former save checked and wrote it
        answerWith(entry);
        return new Edits(List.of());
    }

    /** Whether the draft of a repeat changes a file since its former save. */
    private boolean changesSince(Attempt saved) {
        String draftDirectory = directory();
        return !saved.paths(draftDirectory).isEmpty() || !saved.deleted(draftDirectory).isEmpty();
    }

    /**
     * Ends the attempt of a repeat whose entry left the state the former save gave it, as after a transition somebody
     * performed on it since. A repeat on {@code save} whose draft changes nothing since writes nothing and is
     * answered with the entry, so the caller learns the number of what its first call created. One that would write
     * into the entry, and every {@code finalize}, is refused: the transition does not start in the state the entry is
     * in.
     */
    private Outcome movedOn(Attempt saved, FormerEntry entry) {
        if (guarded.finalizes() || changesSince(saved)) {
            TransitionGuards.Refused elsewhere = guarded.elsewhere();
            return refuse(elsewhere.outcome(), elsewhere.detail(), null);
        }
        answerWith(entry);
        return new Edits(List.of());
    }

    /** Records the entry of a repeat as the one of the attempt: its number, its key and the commit that created it. */
    private void answerWith(FormerEntry entry) {
        allocated = entry.number();
        published = entry.commitId();
        @Nullable DocumentKey key = receiptKey;
        if (key != null) {
            recordKey(new DocumentKey(key.collection(), entry.number()));
        }
    }

    /**
     * Continues the attempt of a repeat (GDR-FORMS-9): the entry exists under its number, so no number is allocated
     * and the counter stays. What the draft changed since the former save is written into the entry: the merged file,
     * the regenerated output and every other file of the directory of the ULID draft key, moved there; a file the
     * draft deletes since is deleted in the entry. A file of the entry the repeat would write or delete that
     * somebody changed since the former save refuses the attempt as the passed-on {@code CONFLICT}
     * ({@link TransitionGuards.OfCall#changedSince}); the fields of the merged file follow {@link StateMerge}. A
     * repeat without such a change writes what the tip holds, so the save writes no commit.
     *
     * @param saved   the attempt of the save, which holds the files of the draft under its ULID key
     * @param attempt the attempt with the entry shown under that key
     * @param entry   the entry
     * @param content the merged file
     */
    private Outcome intoEntry(Attempt saved, Attempt attempt, FormerEntry entry, AttemptWrite content) {
        List<GitTreeEdit> further = new ArrayList<>();
        if (saved.content(documentPath).isPresent()) {
            further.add(new GitTreeEdit.Delete(documentPath));
        }
        String draftDirectory = directory();
        Map<String, String> moves = relocated(saved, draftDirectory, entry.directory(), further);
        List<String> written = new ArrayList<>(moves.values());
        for (String path : saved.deleted(draftDirectory)) {
            String inEntry = entry.inEntry(path, draftDirectory);
            // a file the draft deletes since is deleted in the entry; one it writes again is moved there
            if (!path.equals(documentPath) && saved.mode(path).isEmpty() && saved.mode(inEntry).isPresent()) {
                further.add(new GitTreeEdit.Delete(inEntry));
                written.add(inEntry);
            }
        }
        Optional<TransitionGuards.Refused> changed = guarded.changedSince(entry.commitId(), saved, entry.directory(), written);
        if (changed.isPresent()) {
            return refuse(changed.get().outcome(), changed.get().detail(), null);
        }
        Outcome outcome = checkedEdits(attempt, new Overlay(attempt, documentPath, content, null), content,
                new Destination(unit, documentPath, entry.number(),
                        entry.directory() + "/" + DocumentLayout.DOCUMENT_FILE, further, moves),
                null);
        if (outcome instanceof Edits) {
            answerWith(entry);
        }
        return outcome;
    }

    /**
     * The counter an allocation continues after, or what refuses it (GDR-FORMS-24), decided from a tip of the
     * collection branch: the tip of the clone before the draft of the transition is written
     * ({@link TransitionContext#noAllocation}), and the tip of every attempt of the save. A repository that is not
     * the one its alias writes new documents to, by the registry the definition was given, and one whose tip holds
     * the closing record ({@link RunningNumbers#close}) allocate nothing; a directory at the path of the closing
     * record or of the counter is no missing file and allocates nothing either; a later repository of the alias
     * without a counter of its own continues after the earlier one and is refused without it.
     *
     * @param tip       the tip of the collection branch
     * @param numbering what the allocation needs
     * @return the counter, or the refusal with a detail that names the counter and the rule
     */
    static FormsResult<Long> reached(RunningNumbers.Tip tip, Allocation numbering) {
        return notTaking(tip, numbering).orElseGet(() -> RunningNumbers.reached(tip, numbering.layout().counter(),
                numbering.earlier(), numbering.rollover()));
    }

    /**
     * The refusal of a repository that takes no new entry of its alias, whatever its counter: not the current one by
     * the registry, or closed.
     *
     * @param tip       the tip of the collection branch
     * @param numbering what the allocation needs
     * @return the refusal, or empty for a repository that takes new entries
     */
    static Optional<FormsResult<Long>> notTaking(RunningNumbers.Tip tip, Allocation numbering) {
        String counterPath = numbering.layout().counter();
        RunningNumbers.@Nullable Rollover rollover = numbering.rollover();
        if (rollover != null && !rollover.takesNewEntries()) {
            return Optional.of(refused(StoreOutcome.REFUSED, counterPath + NOT_CURRENT));
        }
        String closedPath = numbering.layout().closed();
        if (tip.content(closedPath).isPresent()) {
            return Optional.of(refused(StoreOutcome.REFUSED, counterPath + CLOSED));
        }
        return tip.isDirectory(closedPath)
                ? Optional.of(refused(StoreOutcome.MALFORMED, RunningNumbers.NO_CLOSING_RECORD)) : Optional.empty();
    }

    private static FormsResult<Long> refused(StoreOutcome outcome, String detail) {
        return FormsResult.passOn(StoreResult.of(outcome, detail));
    }

    /**
     * The moves of the files of a draft's directory into the directory of its number: every file but the merged
     * file, which the step writes itself. The generated output is regenerated in the directory of the number, so one
     * the draft holds is deleted and not moved.
     *
     * @param attempt        the attempt
     * @param draftDirectory the directory of the ULID draft key
     * @param directory      the directory of the number
     * @param further        the further edits of the step, which receive the deletion of a draft's output
     * @return the moves, each from a path of the draft's directory to the same path below the directory of the number
     */
    private Map<String, String> relocated(Attempt attempt, String draftDirectory, String directory,
            List<GitTreeEdit> further) {
        String draftOutput = draftDirectory + "/" + DocumentLayout.OUTPUT_FILE;
        Map<String, String> moves = new LinkedHashMap<>();
        for (String path : attempt.paths(draftDirectory)) {
            if (output.generates() && path.equals(draftOutput)) {
                further.add(new GitTreeEdit.Delete(path));
            } else if (!path.equals(documentPath)) {
                moves.put(path, directory + path.substring(draftDirectory.length()));
            }
        }
        return moves;
    }

    /**
     * Records the keys of the running numbers this step allocates in the receipt of the save (GDR-FORMS-9,
     * GDR-STORE-10): every attempt first records the key of the call, and an attempt that allocates a number replaces
     * it with the key of that number before the store commits, so the receipt holds the key of the attempt the store
     * pushed, also when an exception after the push replaces the result of the save. A save that pushed nothing, whose
     * last attempt may still have recorded an allocated key, gets the key of the call back from {@link TransitionSave}
     * once the save returned or threw. A step that allocates nothing records nothing.
     *
     * @param saveReceipt the receipt of the save, confined to the saving thread
     * @param key         the key of the call: the ULID of the draft of a new entry
     */
    void recordAllocationsIn(SaveReceipt saveReceipt, DocumentKey key) {
        if (allocation != null) {
            this.receipt = Objects.requireNonNull(saveReceipt, "saveReceipt");
            this.receiptKey = Objects.requireNonNull(key, "key");
        }
    }

    /** Records a key in the receipt of the save, when the step has one and the key is known. */
    private void recordKey(@Nullable DocumentKey key) {
        @Nullable SaveReceipt target = receipt;
        if (target != null && key != null) {
            target.recordKey(key);
        }
    }

    /**
     * Whether the store ran the step during its save.
     *
     * @return {@code true} once {@link #apply(Attempt)} was called
     */
    boolean ran() {
        return ran;
    }

    /**
     * Whether the save of the step wrote the commit it returned: a save whose draft changes nothing never runs the step,
     * and one whose tree equals the tip of its attempt writes no commit; both return the tip, whoever wrote it.
     *
     * @param commitId the full id of the commit the save returned
     * @return whether the step ran and the commit is another one than the tip of its last attempt
     */
    boolean wrote(String commitId) {
        return ran && !commitId.equals(lastTip);
    }

    /**
     * Returns the refusal the last attempt captured.
     *
     * @return the outcome, the detail and the findings of the refusal, or empty when the last attempt was not refused
     *         or the step never ran
     */
    Optional<Captured> captured() {
        return Optional.ofNullable(captured);
    }

    /**
     * Returns the running number of the entry of the last attempt, for the facade: the number it allocated, or the
     * number of the entry a former save of the draft created ({@link #published()}).
     *
     * @return the number, or empty when the step allocates none or the last attempt was refused
     */
    Optional<String> allocated() {
        return Optional.ofNullable(allocated);
    }

    /**
     * Returns the commit of the former save that created the entry of the last attempt (GDR-FORMS-9): the remote took
     * its push and the answer was lost, and the call repeats it.
     *
     * @return the full commit id, or empty when the last attempt was no such repeat or was refused
     */
    Optional<String> published() {
        return Optional.ofNullable(published);
    }

    /** The file the attempt writes: the merge of the tip's file, the draft's file and the base. */
    private FormsResult<byte[]> merged(Optional<byte[]> tipContent, Optional<byte[]> draftContent) {
        if (draftContent.isEmpty()) {
            return malformed(documentPath + MISSING_FILE);
        }
        StoreResult<Map<String, @Nullable Object>> draft = codec.decode(draftContent.get());
        if (!draft.isOk()) {
            return malformed(documentPath + ": " + draft.detail());
        }
        @Nullable Map<String, @Nullable Object> tip = null;
        if (tipContent.isPresent()) {
            StoreResult<Map<String, @Nullable Object>> decoded = codec.decode(tipContent.get());
            if (!decoded.isOk()) {
                return malformed(documentPath + ": " + decoded.detail());
            }
            tip = decoded.value();
        }
        FormsResult<Map<String, @Nullable Object>> started = started();
        if (!started.isOk()) {
            return new FormsResult<>(started.outcome(), null, started.detail());
        }
        return codec.encode(StateMerge.merge(tip, Objects.requireNonNull(draft.value()),
                Objects.requireNonNull(started.value()), definition.kind().id()), documentPath);
    }

    /** The base of the merge; an I/O failure while reading the clone is the failure the rules of an attempt answer. */
    private FormsResult<Map<String, @Nullable Object>> started() {
        try {
            return base.get();
        } catch (CloneReader.ReadFailure e) {
            return TransitionGuards.readFailed(e).result();
        }
    }

    /**
     * Validates the data of the files and returns the edits of the file, the regenerated output and the further edits.
     *
     * @param attempt     the attempt, whose tip holds the fields that count as held
     * @param files       the files of the attempt, the file of the document or entry replaced by the content written
     * @param written     the content of the file of the document or entry
     * @param destination where the attempt holds the document or entry and where the edits write it
     * @param staged      the stage checks of the attempt against its tip, applied before the validation; {@code null}
     *                    for a kind without stages and for the checks of a saved commit
     */
    private Outcome checkedEdits(Attempt attempt, OutputCheck.DocumentFiles files, AttemptWrite written,
            Destination destination, @Nullable StagePass staged) {
        String name = destination.unit();
        String path = destination.path();
        FormsResult<Map<String, @Nullable Object>> data = output.data(files, name);
        if (!data.isOk()) {
            return refuse(data.outcome(), Objects.requireNonNull(data.detail()), null);
        }
        Map<String, @Nullable Object> values = Objects.requireNonNull(data.value());
        Optional<Refusal> stageRefusal = checkStages(values, staged);
        if (stageRefusal.isPresent()) {
            return stageRefusal.get();
        }
        SchemaValidator.Evaluation evaluation = validator.evaluate(schema, values);
        ValidationResult validation = evaluation.validation();
        if (!(validation instanceof ValidationResult.Valid)) {
            return refuse(validation.outcome(), validation.detail().orElseThrow(), validation);
        }
        HeldFields held = new HeldFields(() -> attempt.tipContent(path).isEmpty() ? FormsResult.ok(Map.of())
                : output.data(StageChecks.tipFiles(attempt), name), validator, schema);
        Optional<Refusal> brokenReference = checkReferences(values, evaluation.formats(), held);
        if (brokenReference.isPresent()) {
            return brokenReference.get();
        }
        Optional<Refusal> unknownPerson = checkPersons(values, evaluation.formats(), held);
        if (unknownPerson.isPresent()) {
            return unknownPerson.get();
        }
        Optional<Refusal> attachments = checkAttachments(values, attempt, name);
        if (attachments.isPresent()) {
            return attachments.get();
        }
        if (checksRequired()) {
            Optional<Refusal> gateRefusal = checkGate(values);
            if (gateRefusal.isPresent()) {
                return gateRefusal.get();
            }
        }
        return edits(files, written, destination);
    }

    /**
     * Checks the attached files of the attempt (GDR-FORMS-3, {@link AttachmentChecks}): every entry of
     * {@code gdr.files} has its file and every file below {@value DocumentLayout#FILES_DIRECTORY} its entry. The names
     * of the files are read from the tree of the attempt; no content is read.
     *
     * @param values  the data of the attempt
     * @param attempt the attempt
     * @param name    the ULID or the running number the attempt holds the document or entry under
     * @return the refusal, or empty when the entries and the files match
     */
    private Optional<Refusal> checkAttachments(Map<String, @Nullable Object> values, Attempt attempt, String name) {
        String directory = Objects.requireNonNull(output.layout().directory(name).value(), NAME_SEGMENT)
                + "/" + DocumentLayout.FILES_DIRECTORY;
        Map<String, GitTreeEdit.Mode> files = new LinkedHashMap<>();
        attempt.modes(directory).forEach((path, mode) -> files.put(path.substring(directory.length() + 1), mode));
        List<Violation> violations = AttachmentChecks.violations(values, files);
        if (violations.isEmpty()) {
            return Optional.empty();
        }
        ValidationResult.Invalid invalid = new ValidationResult.Invalid(violations);
        return Optional.of(refuse(invalid.outcome(), invalid.detail().orElseThrow(), invalid));
    }

    /**
     * Applies the stage checks of the attempt against its tip.
     *
     * @return the refusal with the stage findings, or empty when there are none or no checks apply
     */
    private Optional<Refusal> checkStages(Map<String, @Nullable Object> values, @Nullable StagePass staged) {
        if (staged == null) {
            return Optional.empty();
        }
        Optional<ValidationResult> stageFindings = staged.checks().check(staged.tipData(), values, staged.attempt());
        if (stageFindings.isEmpty()) {
            return Optional.empty();
        }
        ValidationResult findings = stageFindings.get();
        return Optional.of(refuse(findings.outcome(), findings.detail().orElseThrow(), findings));
    }

    /**
     * The gate of a transition that checks {@code required} (GDR-FORMS-2): no applicable stage may be open, and
     * {@code required} holds for the parts of the applicable stages.
     *
     * @return the refusal, or empty when the gate passes
     */
    private Optional<Refusal> checkGate(Map<String, @Nullable Object> values) {
        @Nullable StageChecks gate = stageChecks;
        List<String> open = gate == null ? List.of() : gate.openStages(values);
        if (!open.isEmpty()) {
            return Optional.of(refuse(FormsOutcome.STAGES_OPEN, TransitionOutcomes.stagesOpen(open), null));
        }
        ValidationResult required = validator.required(schema, values);
        if (gate != null) {
            required = gate.applicableOnly(required, values);
        }
        if (!(required instanceof ValidationResult.Valid)) {
            return Optional.of(refuse(required.outcome(), required.detail().orElseThrow(), required));
        }
        return Optional.empty();
    }

    /**
     * The edits of a checked attempt: the file, the regenerated output when the kind generates one, and the further
     * edits; a refusal when the output cannot be generated.
     */
    private Outcome edits(OutputCheck.DocumentFiles files, AttemptWrite written, Destination destination) {
        List<GitTreeEdit> edits = new ArrayList<>();
        edits.add(new GitTreeEdit.Put(destination.writtenPath(), written.document()));
        byte @Nullable [] status = written.status();
        if (status != null) {
            edits.add(new GitTreeEdit.Put(AttemptWrite.statusPath(destination.writtenPath()), status));
        }
        if (output.generates()) {
            FormsResult<byte[]> generated = output.generate(files, destination.unit());
            if (!generated.isOk()) {
                return refuse(generated.outcome(), Objects.requireNonNull(generated.detail()), null);
            }
            String outputPath = Objects.requireNonNull(output.outputPath(destination.writtenUnit()).value());
            edits.add(new GitTreeEdit.Put(outputPath, Objects.requireNonNull(generated.value())));
        }
        edits.addAll(destination.further());
        edits.addAll(written.records());
        return new Edits(edits, Map.of(), destination.moves());
    }

    /**
     * Checks the fields of valid data that reference a document or a catalog entry ({@link CatalogReferences}): the
     * link fields (GDR-FORMS-8), with the catalogs a schema restricts one to (GDR-FORMS-12), then the tag fields
     * (GDR-FORMS-10).
     *
     * @return the refusal, or empty when every link and every tag passes
     */
    private Optional<Refusal> checkReferences(Map<String, @Nullable Object> values,
            List<SchemaValidator.FormatAnnotation> formats, HeldFields held) {
        Optional<Refusal> brokenLink = refusal(references.links(values, formats, held), values);
        if (brokenLink.isPresent()) {
            return brokenLink;
        }
        return refusal(references.tags(values, formats, held), values);
    }

    /** The refusal of a check of references: its failure passed on, or its violations as invalid data. */
    private Optional<Refusal> refusal(CatalogReferences.Checked checked, Map<String, @Nullable Object> values) {
        FormsResult<?> failure = checked.failure();
        if (failure != null) {
            @Nullable String detail = failure.detail();
            return Optional.of(refuse(failure.outcome(), detail == null ? NO_DETAIL : detail, null));
        }
        return invalid(checked.violations(), values);
    }

    /**
     * The refusal of violations as invalid data, or empty when there are none; a violation in a field marked as
     * personal data names no key the schema does not declare (GDR-FORMS-21).
     */
    private Optional<Refusal> invalid(List<Violation> violations, Map<String, @Nullable Object> values) {
        if (violations.isEmpty()) {
            return Optional.empty();
        }
        ValidationResult.Invalid invalid = new ValidationResult.Invalid(schema.named(violations, values));
        return Optional.of(refuse(invalid.outcome(), invalid.detail().orElseThrow(), invalid));
    }

    /**
     * Checks every newly entered person field of valid data (GDR-FORMS-13): a value the data of the attempt's tip holds
     * in the same field, as {@link LinkFields#entered} counts it, passes unchecked; for any other value the directory
     * decides.
     * A current member passes; a former member, a malformed pseudonym and a pseudonym without entry are a
     * {@link Violation} at the pointer of the field with the message {@value #NOT_A_CURRENT_MEMBER}; any other
     * non-success of the directory, or tip data that cannot be read, ends the check with its outcome passed on.
     *
     * @param values  the valid data of the attempt
     * @param formats the {@code format} annotations of their evaluation
     * @param held    the comparison with the tip of the attempt, whose values count as held
     * @return the refusal, or empty when every newly entered person field names a current member
     */
    private Optional<Refusal> checkPersons(Map<String, @Nullable Object> values,
            List<SchemaValidator.FormatAnnotation> formats, HeldFields held) {
        List<LinkFields.Field> fields = LinkFields.collect(values, formats, LinkFields.PERSON_FORMAT);
        if (fields.isEmpty()) {
            return Optional.empty();
        }
        FormsResult<List<LinkFields.Field>> entered = held.entered(fields, values, LinkFields.PERSON_FORMAT);
        if (!entered.isOk()) {
            return Optional.of(refuse(entered.outcome(), Objects.requireNonNull(entered.detail()), null));
        }
        List<Violation> violations = new ArrayList<>();
        for (LinkFields.Field field : Objects.requireNonNull(entered.value())) {
            StoreResult<PersonEntry> entry = persons.entry(field.text());
            boolean member = entry.isOk() && entry.value() instanceof PersonEntry.Member;
            if (member) {
                continue;
            }
            if (!entry.isOk() && !notAMember(entry.outcome())) {
                FormsResult<Void> passed = FormsResult.passOn(entry);
                return Optional.of(refuse(passed.outcome(), Objects.requireNonNull(passed.detail()), null));
            }
            violations.add(new Violation(field.pointer(), NOT_A_CURRENT_MEMBER));
        }
        return invalid(violations, values);
    }

    /** Whether a non-success of the directory says that a pseudonym names no current member. */
    private static boolean notAMember(StoreResult.Outcome outcome) {
        return outcome == StoreOutcome.MALFORMED || NO_ENTRY.equals(outcome);
    }

    /** Whether the transition checks {@code required}: it leaves the initial state, or it finalizes (GDR-FORMS-2). */
    private boolean checksRequired() {
        String initialState = AttemptWrite.initialState(definition);
        boolean leavesInitial = transition.from().equals(initialState) && !transition.to().equals(initialState);
        return leavesInitial || guarded.finalizes();
    }

    private Refusal refuse(FormsResult.Outcome outcome, String detail, @Nullable ValidationResult findings) {
        captured = new Captured(outcome, detail, findings);
        return new Refusal();
    }

    private static <T> FormsResult<T> malformed(String detail) {
        return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, detail));
    }

    /**
     * The refusal of an attempt, captured for {@link DocumentTransitions}.
     *
     * @param outcome  the outcome of the refusal, never {@link FormsOutcome#OK}
     * @param detail   the detail, free of anything GDR-NFR-3 forbids
     * @param findings the findings of a refused validation or {@code required} check; {@code null} otherwise
     */
    record Captured(FormsResult.Outcome outcome, String detail, @Nullable ValidationResult findings) {
    }

    /**
     * What the allocation of a running number needs (GDR-FORMS-9).
     *
     * @param layout    the layout of the numbered kind: the counter file and the directories of the entries
     * @param numbering the numbering of the kind
     * @param earlier   the counter of an earlier repository of the alias, which a repository without a counter file
     *                  continues after (GDR-FORMS-24); {@code null} for an alias without one
     * @param rollover  the registry and the entry of the repository, which allocates only while it is the one its
     *                  alias writes new documents to (GDR-FORMS-24); {@code null} for a definition given no registry
     */
    record Allocation(DocumentLayout layout, Numbering numbering, RunningNumbers.@Nullable Earlier earlier,
    RunningNumbers.@Nullable Rollover rollover) {
    }

    /**
     * Where an attempt holds a document or entry and where the edits of the step write it: the same directory, except
     * for the first save of a new entry of a numbered kind, which the attempt holds in the directory of the ULID of
     * its draft and the edits write into the directory of its running number (GDR-FORMS-9).
     *
     * @param unit        the ULID or the running number the attempt holds the document or entry under
     * @param path        the path of its file in the attempt
     * @param writtenUnit the ULID or the running number the edits write it under
     * @param writtenPath the path of its file the edits write
     * @param further     the further edits of an allocation or the part a stage operation writes, none otherwise
     * @param moves       the moves of an allocation, the destination per source path, none otherwise
     */
    private record Destination(String unit, String path, String writtenUnit, String writtenPath,
    List<GitTreeEdit> further, Map<String, String> moves) {

        /** A document or entry the edits write where the attempt holds it. */
        static Destination inPlace(String unit, String path, List<GitTreeEdit> further) {
            return new Destination(unit, path, unit, path, further, Map.of());
        }
    }

    /**
     * The stage checks of one attempt: the checks of the save, the data of the tip and the attempt.
     *
     * @param checks  the stage checks of the save
     * @param tipData the data of the tip of the attempt, joined with its parts
     * @param attempt the attempt
     */
    private record StagePass(StageChecks checks, Map<String, @Nullable Object> tipData, Attempt attempt) {
    }

    /**
     * The files of an attempt, with the file of the document or entry replaced by the content the step writes, and the
     * part of a stage operation by the part the step writes. A symbolic link the attempt holds at any other path is no
     * regular file, as for the check of a commit.
     */
    private static final class Overlay implements OutputCheck.DocumentFiles {

        private final Attempt attempt;
        private final String path;
        private final AttemptWrite content;
        private final GitTreeEdit.@Nullable Put part;

        Overlay(Attempt attempt, String path, AttemptWrite content, GitTreeEdit.@Nullable Put part) {
            this.attempt = attempt;
            this.path = path;
            this.content = content;
            this.part = part;
        }

        @Override
        public Optional<byte[]> content(String requested) {
            if (path.equals(requested)) {
                return Optional.of(content.document().clone());
            }
            byte @Nullable [] status = content.status();
            if (status != null && AttemptWrite.statusPath(path).equals(requested)) {
                return Optional.of(status.clone());
            }
            GitTreeEdit.@Nullable Put written = part;
            if (written != null && written.path().equals(requested)) {
                return Optional.of(written.content());
            }
            return attempt.content(requested);
        }

        @Override
        public List<String> paths(String directory) {
            return attempt.paths(directory);
        }

        @Override
        public boolean irregular(String requested) {
            return !written(requested)
                    && attempt.mode(requested).filter(GitTreeEdit.Mode.SYMLINK::equals).isPresent();
        }

        @Override
        public List<String> irregularPaths(String directory) {
            return attempt.modes(directory).entrySet().stream()
                    .filter(file -> file.getValue() == GitTreeEdit.Mode.SYMLINK && !written(file.getKey()))
                    .map(Map.Entry::getKey).toList();
        }

        /**
         * Whether the step writes a path, as a regular file whatever the attempt holds there. Without a status the
         * step takes the file of the document as the attempt holds it and writes neither.
         */
        private boolean written(String requested) {
            if (content.status() != null
                    && (path.equals(requested) || AttemptWrite.statusPath(path).equals(requested))) {
                return true;
            }
            GitTreeEdit.@Nullable Put put = part;
            return put != null && put.path().equals(requested);
        }
    }
}
