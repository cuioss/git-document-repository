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
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;


import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RepositoryOperations.GitCommitInfo;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Ulid;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * What one kind brings to the transitions of {@link DocumentTransitions}: the reader of the writer's bare clone, the
 * layout, the codec and the output check of the kind, the resolution of link targets of the application, the person
 * directory that decides about a newly entered person field (GDR-FORMS-13), and the
 * lookups per key that the transitions share (the
 * collection check, the path of the file, the branch the current state is read from, the current state, the
 * transition, the finalize transition a retry resumes with the commit it finalizes, decided by commit ancestry for a
 * per-document key and against the highest version for a numbered one and resumed only when its
 * saved state was entered from the transition's {@code from} by a commit that names the transition, and the step of a save, which
 * gets the layout and the numbering of a numbered kind for a new entry whose
 * key is the ULID of its draft, GDR-FORMS-9, and, for a kind whose workflow declares stages, the {@link StageChecks}
 * of the save with the stage operation of a {@code complete} or {@code reopen}, GDR-FORMS-5; the lookup of a stage and
 * the path of its part).
 */
final class TransitionContext {

    /** The trailer of a version commit that names the full id of its finalized source commit, written by the store. */
    static final String SOURCE_COMMIT = "Source-Commit";

    private static final String VALID_KEY = "a key holds a valid name segment";

    private final DocumentDefinition definition;
    private final Repository repository;
    private final CloneReader clone;
    private final RepositoryReader reader = new RepositoryReader();
    private final DocumentLayout layout;
    private final YamlDocumentCodec codec;
    private final OutputCheck output;
    private final LinkTargets links;
    private final PersonDirectory persons;
    private final StageChecks.@Nullable Kit stageKit;
    private final TransitionGuards guards;

    /**
     * Creates the context of a kind.
     *
     * @param repository the bare clone of the writer
     * @param definition the kind, its schema, its workflow and its template
     * @param links      the resolution of the targets of the link fields, handed to every step
     * @param persons    the person directory that decides about a newly entered person field, handed to every step
     * @throws NullPointerException     if {@code repository} is {@code null}
     * @throws IllegalArgumentException if the layout of the kind cannot be created ({@link DocumentLayout})
     */
    TransitionContext(Repository repository, DocumentDefinition definition, LinkTargets links, PersonDirectory persons) {
        this.clone = new CloneReader(repository);
        this.repository = repository;
        this.definition = definition;
        this.layout = new DocumentLayout(definition.kind(), definition.schema());
        this.codec = new YamlDocumentCodec(definition.schema());
        this.output = new OutputCheck(definition.kind(), definition.schema(), definition.units(), definition.template());
        this.links = links;
        this.persons = persons;
        List<Stage> stages = definition.stages().stages();
        // the definition refuses stages of a numbered kind, so a kit is only ever built for a per-document kind
        this.stageKit = stages.isEmpty() ? null
                : new StageChecks.Kit(stages, definition.schema(), new SchemaValidator(), layout, codec, output);
        this.guards = new TransitionGuards(definition.units(), stages, new VersionHistory(clone), clone, layout,
                definition.kind().isNumbered(), output.generates());
    }

    /**
     * The rules that hold for the commit a call saves (GDR-FORMS-17, GDR-FORMS-19, GDR-FORMS-20).
     *
     * @return the rules of the kind
     */
    TransitionGuards guards() {
        return guards;
    }

    /**
     * Whether the draft of a caller holds changed content of a document or entry (GDR-FORMS-5, {@link ContentChange}):
     * its files differ from those of the commit its changes count from ({@link CloneReader#startCommit}), beyond what
     * the library writes itself. That is what a save applies: after a save that kept a newer draft, the changes since
     * the draft commit it applied. Every file of the draft counts when it shares no commit with the branch, and while
     * the branch holds no file of the document or entry, since there is no saved content it could repeat: also under
     * the ULID of an entry a former save numbered, where the call then saves nothing. A caller without a draft holds
     * none.
     *
     * @param pseudonym the pseudonym of the caller
     * @param key       the document or entry
     * @return {@link FormsOutcome#OK} with whether the draft holds changed content, or the passed-on outcome of a
     *         draft reference that cannot be named
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    FormsResult<Boolean> draftHoldsContent(String pseudonym, DocumentKey key) {
        StoreResult<String> named = StoreReferences.draft(pseudonym, key);
        if (!named.isOk()) {
            return FormsResult.passOn(named);
        }
        String reference = Objects.requireNonNull(named.value());
        Optional<String> draft = clone.tip(reference);
        if (draft.isEmpty()) {
            return FormsResult.ok(false);
        }
        String directory = directory(key);
        var after = ContentChange.Side.of(clone.savedCommit(draft.get()), directory);
        @Nullable String tip = tipOf(key);
        if (tip == null || clone.savedCommit(tip).blobIds(directory).isEmpty()) {
            return FormsResult.ok(ContentChange.between(ContentChange.Side.EMPTY, after, guards.scope(directory)));
        }
        Optional<String> started = clone.startCommit(reference, draft.get(), branchOf(key));
        if (started.isEmpty()) {
            return FormsResult.ok(ContentChange.between(ContentChange.Side.EMPTY, after, guards.scope(directory)));
        }
        String start = started.get();
        if (clone.changes(start, draft.get()).stream()
                .noneMatch(change -> change.path().startsWith(directory + "/"))) {
            return FormsResult.ok(false);
        }
        return FormsResult.ok(ContentChange.between(ContentChange.Side.of(clone.savedCommit(start), directory), after,
                guards.scope(directory)));
    }

    /**
     * Checks that the edits of a call stay in the directory of the document or entry it names (GDR-FORMS-22).
     *
     * @param edits the edits of the call
     * @param key   the document or entry
     * @return the refusal of an edit outside the directory, or empty
     */
    Optional<TransitionGuards.Refused> foreignEdits(List<GitTreeEdit> edits, DocumentKey key) {
        return OwnFiles.edits(edits, directory(key));
    }

    /**
     * Checks that the draft of a caller changes no file outside the directory of a document or entry (GDR-FORMS-22),
     * whoever wrote it there.
     *
     * @param pseudonym the pseudonym of the caller
     * @param key       the document or entry
     * @return the refusal of a draft that does, the passed-on outcome of a draft reference that cannot be named, or
     *         empty
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    Optional<TransitionGuards.Refused> foreignDraft(String pseudonym, DocumentKey key) {
        return OwnFiles.draft(clone, StoreReferences.draft(pseudonym, key), branchOf(key), directory(key));
    }

    /**
     * Checks that a key of a numbered kind names an entry (GDR-FORMS-9), on the clone as it is:
     * {@link TransitionGuards#unknownEntry} with the tip of the collection branch.
     *
     * @param key the document or entry
     * @return the refusal of a key that names no entry, or empty
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    Optional<TransitionGuards.Refused> unknownEntry(DocumentKey key) {
        return guards.unknownEntry(key,
                definition.kind().isNumbered() && clone.isDirectory(StoreReferences.target(key), directory(key)));
    }

    /**
     * Checks that the repository allocates the running number of a new entry (GDR-FORMS-24), on the clone as it is:
     * the decision of the step ({@link TransitionStep#reached}) with the tip of the collection branch, so a
     * transition on {@code save} or {@code finalize} that is refused for it ends before its draft is written
     * ({@link TransitionSave}).
     *
     * @param key the document or entry
     * @return the refusal, or empty for a key that is given no number and for a repository that allocates one
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    Optional<TransitionGuards.Refused> noAllocation(DocumentKey key) {
        TransitionStep.@Nullable Allocation numbering = allocation(key);
        if (numbering == null) {
            return Optional.empty();
        }
        FormsResult<Long> reached = TransitionStep.reached(collectionTip(key), numbering);
        return reached.isOk() ? Optional.empty()
                : Optional.of(new TransitionGuards.Refused(reached.outcome(),
                Objects.requireNonNull(reached.detail())));
    }

    /**
     * Tells whether a former save applied the draft of a new entry without settling it, on the clone as it is
     * ({@link CloneReader#applied}): the remote may have taken that save, and the call is then the repeat of a first
     * call whose entry exists and needs no number (GDR-FORMS-9).
     *
     * @param key   the document or entry
     * @param draft the full name of the draft reference
     * @return whether the key is that of a new entry and a save applied a commit of its draft
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    boolean appliedBefore(DocumentKey key, String draft) {
        return allocation(key) != null && clone.applied(draft, StoreReferences.target(key)).isPresent();
    }

    /**
     * Tells whether the draft of a new entry exists, on the clone as it is: only such a call can be the repeat of a
     * first call (GDR-FORMS-9).
     *
     * @param key   the document or entry
     * @param draft the full name of the draft reference
     * @return whether the key is that of a new entry and its draft exists
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    boolean draftedEntry(DocumentKey key, String draft) {
        return allocation(key) != null && clone.exists(draft);
    }

    /**
     * Tells whether a new entry needs the counter of the earlier repository, on the clone as it is (GDR-FORMS-24): its
     * repository takes new entries and holds no counter file. A refusal of {@link #noAllocation} then rests on a
     * counter the repository may no longer need, because another instance saved its first entry since the clone was
     * fetched.
     *
     * @param key the document or entry
     * @return whether the number of the entry comes from the earlier counter
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    boolean needsEarlierCounter(DocumentKey key) {
        TransitionStep.@Nullable Allocation numbering = allocation(key);
        RunningNumbers.Tip tip = collectionTip(key);
        return numbering != null && TransitionStep.notTaking(tip, numbering).isEmpty()
                && RunningNumbers.isWithoutCounter(tip, layout.counter());
    }

    private RunningNumbers.Tip collectionTip(DocumentKey key) {
        return RunningNumbers.Tip.of(clone, StoreReferences.target(key));
    }

    private String directory(DocumentKey key) {
        return Objects.requireNonNull(layout.directory(key.id()).value(), VALID_KEY);
    }

    /**
     * The tip of the branch the current state is read from, {@link #branchOf(DocumentKey)}.
     *
     * @param key the document or entry
     * @return the full id of the tip, or {@code null} when the branch is absent
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    @Nullable
    String tipOf(DocumentKey key) {
        return clone.tip(branchOf(key)).orElse(null);
    }

    /**
     * The reader of the writer's bare clone.
     *
     * @return the reader
     */
    CloneReader reader() {
        return clone;
    }

    /**
     * The codec of the file of a document or entry.
     *
     * @return the codec
     */
    YamlDocumentCodec codec() {
        return codec;
    }

    /**
     * Checks that a key is of the collection of the kind.
     *
     * @param key the document or entry
     * @throws IllegalArgumentException if the key is not of the collection of the kind
     */
    void requireCollection(DocumentKey key) {
        Kind kind = definition.kind();
        DocumentCollection collection = key.collection();
        DocumentCollection.Kind expected = kind.isNumbered() ? DocumentCollection.Kind.NUMBERED
                : DocumentCollection.Kind.PER_DOCUMENT;
        if (!collection.name().equals(kind.collection()) || collection.kind() != expected
                || !collection.path().equals(kind.path())) {
            throw new IllegalArgumentException("key: not of the collection of the kind");
        }
    }

    /**
     * The path of the file of a document or entry.
     *
     * @param key the document or entry, of the collection of the kind
     * @return the repository-relative path of {@value DocumentLayout#DOCUMENT_FILE} in its directory
     */
    String documentPath(DocumentKey key) {
        return Objects.requireNonNull(layout.document(key.id()).value(), VALID_KEY);
    }

    /**
     * The id of the kind, which every save records in the file of a document or entry (GDR-FORMS-15).
     *
     * @return the id of the kind
     */
    String kindId() {
        return definition.kind().id();
    }

    /**
     * The initial state of the workflow of the kind.
     *
     * @return the initial state
     */
    String initialState() {
        return definition.units().initialState();
    }

    /**
     * The branch the current state is read from: the local target branch of the key, else {@code main}.
     *
     * @param key the document or entry
     * @return the full name of the branch
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    String branchOf(DocumentKey key) {
        String target = StoreReferences.target(key);
        return clone.exists(target) ? target : StoreReferences.MAIN;
    }

    /**
     * Reads the current state of a document or entry from its status on {@link #branchOf(DocumentKey)}.
     *
     * @param key          the document or entry
     * @param documentPath the path of its file
     * @return the state, see {@link DocumentStatus#read}
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    FormsResult<String> currentState(DocumentKey key, String documentPath) {
        String branch = branchOf(key);
        return DocumentStatus.state(codec, path -> clone.read(branch, path), documentPath, kindId(),
                definition.units());
    }


    /**
     * The transition that saves the content of a document in a state (GDR-FORMS-5), whose right every call needs
     * that changes the content there.
     *
     * @param state a state
     * @return the transition ({@link DocumentUnits#save}), or empty for a state that takes no changed content
     */
    Optional<Transition> saveOf(String state) {
        return definition.units().save(state);
    }

    /**
     * The transitions of the workflow of the kind that leave a state.
     *
     * @param state a state
     * @return the transitions the engine offers a document in the state ({@link DocumentUnits#offered}), in the order
     *         of the unit
     */
    List<Transition> transitionsFrom(String state) {
        return definition.units().offered(state, Instant.now());
    }

    /**
     * Looks a transition of the workflow of the kind up.
     *
     * @param name  the id of the transition
     * @param state the current state of the document or entry
     * @return the transition, see {@link DocumentUnits#transition(String, String)}
     */
    FormsResult<Transition> transition(String name, String state) {
        return definition.units().transition(name, state);
    }

    /**
     * Finds the transition on {@code finalize} that a retry resumes (GDR-FORMS-5): a transition of that id whose
     * {@code from} is not the current state, but whose mechanism is {@code finalize} and whose {@code to} is the current
     * state, as after a finalize transition whose save succeeded and whose finalize did not.
     *
     * @param name  the id of the transition
     * @param state the current state of the document or entry
     * @return the transition, or empty when the workflow has no such transition
     */
    Optional<Transition> resumable(String name, String state) {
        return definition.units().transitions().stream().filter(found -> found.id().equals(name)
                && found.mechanism() == Mechanism.FINALIZE && found.to().equals(state)).findFirst();
    }

    /**
     * The commit a resumed finalize finalizes, when the clone shows no version of the saved state: the tip of the local
     * target branch of the key, whose file of the document or entry carries the {@code to} of the transition as its
     * state, unless a version of the key already holds that tip.
     * <p>
     * For a per-document key the saved state has its version when a version of the key points at a commit that has the
     * tip in its history ({@link CloneReader#contains}): the store writes a version commit with the saved tip as its
     * second parent, or onto an absent {@code main} as its only parent, so the version of the saved state is decided by
     * commit ancestry. A cycle that returns to data byte-identical to an earlier version, such as {@code approved} to
     * {@code draft} and back to {@code approved} unchanged, is a new saved commit and is finalized again.
     * <p>
     * For a numbered key the version commit has only {@code main} as its parent, so its ancestry does not name the
     * saved commit; its trailer {@value #SOURCE_COMMIT}, which the store writes with the full id of the finalized
     * source commit, does. The target branch of a numbered kind is shared by every entry, so the tip moves without the
     * entry changing. The saved state has its version when the newest commit of the tip's history that changed the
     * entry's file is in the history of that trailer's commit of the highest version, older versions being ignored; so a
     * cycle whose data is byte-identical to the highest version but that was never finalized changed the file after that
     * commit and is finalized on retry, and a save of another entry changes nothing. Only a version commit without the
     * trailer falls back to the byte comparison: its saved state has its version when the file of the highest version is
     * byte for byte the file of the tip.
     * <p>
     * The caller fetches first, so the clone mirrors the remote's branches and Git tags, an unpushed local version of a
     * failed finalize attempt pruned; the finalize of the store fetches again and refuses, by its pin, a branch that
     * moved since. This method only locates the tip: its data, which a later save in the {@code to} state may have
     * changed, are checked as a finalize checks them, {@code required} included, before the finalize
     * ({@link TransitionSave#resumeFinalize}).
     *
     * @param key          the document or entry
     * @param documentPath the path of its file
     * @param transition   the transition on {@code finalize} that is resumed
     * @return {@link FormsOutcome#OK} with the full id of the tip to finalize, or with empty when there is no target
     *         branch, its tip holds no file of the document or entry or its status names another state, or a version
     *         of the key already holds that tip; the result of {@link DocumentStatus#state} when the status of the tip
     *         cannot be read, which ends the resumed finalize with that outcome passed on (GDR-FORMS-5)
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone, a version or source commit the clone
     *                                 does not hold included
     */
    FormsResult<Optional<String>> tipWithoutVersion(DocumentKey key, String documentPath, Transition transition) {
        Optional<String> tip = clone.tip(StoreReferences.target(key));
        if (tip.isEmpty()) {
            return FormsResult.ok(Optional.empty());
        }
        Optional<byte[]> saved = clone.readAt(tip.get(), documentPath);
        if (saved.isEmpty()) {
            return FormsResult.ok(Optional.empty());
        }
        String tipId = tip.get();
        FormsResult<String> state = DocumentStatus.state(codec, path -> clone.readAt(tipId, path), documentPath,
                kindId(), definition.units());
        if (!state.isOk()) {
            return new FormsResult<>(state.outcome(), null, state.detail());
        }
        if (!transition.to().equals(state.value())) {
            return FormsResult.ok(Optional.empty());
        }
        FormsResult<Boolean> finalized = definition.kind().isNumbered()
                ? latestVersionHolds(key, tip.get())
                : FormsResult.ok(anyVersionContains(key, tip.get()));
        if (!finalized.isOk()) {
            return new FormsResult<>(finalized.outcome(), null, finalized.detail());
        }
        return FormsResult.ok(Boolean.TRUE.equals(finalized.value()) ? Optional.empty() : tip);
    }

    /**
     * The commit through which the saved state of a resumed finalize was entered by that finalize transition
     * (GDR-FORMS-5): the oldest commit of the trailing run of commits of the target branch that changed the status and
     * whose status names the {@code to} of the transition, when the run was entered from its {@code from} and that
     * commit carries the id of the transition in its trailer {@code Transition}. The newest commit that changed the
     * status to another state must hold {@code from}; when every commit that changed the status holds {@code to}, the
     * status was created in that state, and the document without a status before it counts as in the initial state. The
     * trailer tells the finalize of this transition
     * from another transition with the same {@code from} and {@code to}, and from a commit written outside
     * {@link DocumentTransitions}, neither of which is resumed. The commits are read with
     * {@link RepositoryReader#history(Repository, String, String, int)} from the tip, as {@link Deadlines} reads the
     * entering of a state, in pages of {@value Deadlines#FIRST_PAGE} commits that double while the run goes on.
     *
     * @param tipCommitId  the full id of the tip of the target branch, whose status names the {@code to} state
     * @param documentPath the path of the file of the document or entry
     * @param transition   the transition on {@code finalize} that is resumed
     * @return {@link FormsOutcome#OK} with the full id of the entering commit, or with empty when the run was not
     *         entered from {@code from} or its entering commit does not carry the id of the transition; the passed-on
     *         outcome of a history that cannot be read; the result of {@link DocumentStatus#state} for a revision
     *         whose status cannot be read
     * @throws CloneReader.ReadFailure for an I/O failure while reading a revision of the status or the entering commit
     */
    FormsResult<Optional<String>> enteredThrough(String tipCommitId, String documentPath, Transition transition) {
        int limit = Deadlines.FIRST_PAGE;
        String statusPath = DocumentStatus.path(documentPath);
        while (true) {
            GitResult<List<GitCommitInfo>> history = reader.history(repository, tipCommitId, statusPath, limit);
            if (!history.isOk()) {
                return FormsResult.passOn(StoreResult.passOn(history));
            }
            List<GitCommitInfo> commits = Objects.requireNonNull(history.value());
            @Nullable String entering = null;
            for (GitCommitInfo changed : commits) {
                FormsResult<String> state = DocumentStatus.state(codec, path -> clone.readAt(changed.id(), path),
                        documentPath, kindId(), definition.units());
                if (!state.isOk()) {
                    return new FormsResult<>(state.outcome(), null, state.detail());
                }
                if (!transition.to().equals(state.value())) {
                    return FormsResult.ok(entered(entering, transition, transition.from().equals(state.value())));
                }
                entering = changed.id();
            }
            if (commits.size() < limit || limit > Integer.MAX_VALUE / 2) {
                return FormsResult.ok(entered(entering, transition, transition.from().equals(initialState())));
            }
            limit *= 2;
        }
    }

    /**
     * Whether the clone as it is shows that the state of the tip of the target branch was not entered through a
     * finalize transition, so that the transition has no finalize of its own to resume, whatever a fetch brings: the
     * history of a branch only grows. The versions of the key are not read. Before a fetch the clone may hold the
     * reference of a version whose push failed, which says nothing about the remote
     * ({@link #tipWithoutVersion} is read after the fetch).
     *
     * @param key          the document or entry
     * @param documentPath the path of its file
     * @param transition   a transition on {@code finalize} into the state of the tip
     * @return whether the state was entered otherwise; {@code false} without a target branch and for a history or a
     *         state that cannot be read
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    boolean enteredOtherwise(DocumentKey key, String documentPath, Transition transition) {
        Optional<String> tip = clone.tip(StoreReferences.target(key));
        if (tip.isEmpty()) {
            return false;
        }
        FormsResult<Optional<String>> entered = enteredThrough(tip.get(), documentPath, transition);
        return entered.isOk() && Objects.requireNonNull(entered.value()).isEmpty();
    }

    /** The entering commit of a run entered from {@code from}, when it carries the id of the transition. */
    private Optional<String> entered(@Nullable String entering, Transition transition, boolean fromState) {
        if (entering == null || !fromState
                || !clone.trailerValues(entering, Attestation.TRANSITION).contains(transition.id())) {
            return Optional.empty();
        }
        return Optional.of(entering);
    }

    /**
     * Whether the finalize that entered a state is complete (GDR-FORMS-5): a version of the key holds the commit that
     * entered the state. For a per-document key a version commit has that commit in its history; for a numbered key a
     * version holds it by the rule of {@link #versionHolds}. A save within the finalized state, a stage operation or a
     * transition that stays there, moves the tip and leaves the entering commit where it is, so the finalize stays
     * complete; a finalize that failed wrote no version that holds its entering commit and stays resumable. A version
     * without the trailer {@value #SOURCE_COMMIT}, which only the bytes of its file can be compared for, counts only
     * as the highest one: an earlier one with the same bytes says nothing about a later save.
     *
     * @param key      the document or entry
     * @param entering the full id of the commit that entered the state ({@link #enteredThrough})
     * @return {@link FormsOutcome#OK} with whether a version holds it
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    FormsResult<Boolean> finalizeComplete(DocumentKey key, String entering) {
        List<String> versions = clone.versionTargets(key);
        if (!definition.kind().isNumbered()) {
            return FormsResult.ok(versions.stream().anyMatch(version -> clone.contains(version, entering)));
        }
        for (int index = 0; index < versions.size(); index++) {
            String versionCommit = versions.get(index);
            boolean compared = index == versions.size() - 1
                    || !clone.trailerIds(versionCommit, SOURCE_COMMIT).isEmpty();
            FormsResult<Boolean> holds = compared ? versionHolds(versionCommit, key, entering)
                    : FormsResult.ok(false);
            if (!holds.isOk() || Boolean.TRUE.equals(holds.value())) {
                return holds;
            }
        }
        return FormsResult.ok(false);
    }

    /** Whether a version of a per-document key points at a commit that has the tip in its history. */
    private boolean anyVersionContains(DocumentKey key, String tipCommitId) {
        for (String versionCommit : clone.versionTargets(key)) {
            if (clone.contains(versionCommit, tipCommitId)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the highest version of a numbered key holds the saved state of the tip, by the rule of
     * {@link #versionHolds}.
     *
     * @return {@link FormsOutcome#OK} with whether it does, {@code false} for a key without a version
     */
    private FormsResult<Boolean> latestVersionHolds(DocumentKey key, String tipCommitId) {
        Optional<String> latest = clone.latestVersionTarget(key);
        if (latest.isEmpty()) {
            return FormsResult.ok(false);
        }
        return versionHolds(latest.get(), key, tipCommitId);
    }

    /**
     * Whether the kind is numbered (GDR-FORMS-9).
     *
     * @return whether the entries of the kind carry running numbers
     */
    boolean numbered() {
        return definition.kind().isNumbered();
    }

    /**
     * Whether a version commit of a numbered entry holds the saved state of a commit (GDR-FORMS-5): the newest commit
     * of the saved commit's history that changed a file of the entry's directory is in the history of the commit the
     * trailer {@value #SOURCE_COMMIT} of the version commit names. The target branch of a numbered kind is shared by
     * every entry, so the saved commit may be the save of another entry, and the trailer is never compared with it for
     * equality. Only for a version commit without that trailer, the file {@value DocumentLayout#DOCUMENT_FILE} of the
     * version is byte for byte that of the saved commit. A commit that changed nothing but files of the reserved
     * directory of the entry is no content and is passed over; one walk finds the newest other one and reads no
     * commit beyond it ({@link CloneReader#newestContentChange}).
     *
     * @param versionCommitId the full id of the version commit, or of a Git tag of it
     * @param key             the entry
     * @param savedCommitId   the full id of the saved commit, which holds the entry's directory
     * @return {@link FormsOutcome#OK} with whether it does, {@code false} when no commit of the saved commit's history
     *         changed a file of the entry outside its reserved directory
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone, a version or source commit the clone
     *                                 does not hold and a trailer that names no commit id included
     */
    FormsResult<Boolean> versionHolds(String versionCommitId, DocumentKey key, String savedCommitId) {
        List<String> sources = clone.trailerIds(versionCommitId, SOURCE_COMMIT);
        if (sources.isEmpty()) {
            String documentPath = documentPath(key);
            Optional<byte[]> finalized = clone.readAt(versionCommitId, documentPath);
            Optional<byte[]> saved = clone.readAt(savedCommitId, documentPath);
            return FormsResult.ok(finalized.isPresent() && saved.isPresent()
                    && Arrays.equals(finalized.get(), saved.get()));
        }
        Optional<String> changed = clone.newestContentChange(savedCommitId, directory(key));
        return FormsResult.ok(changed.isPresent()
                && sources.stream().anyMatch(source -> clone.contains(source, changed.get())));
    }

    /**
     * The step of a save of a call, merging the file against a base.
     *
     * @param call the transition
     * @param base reads the decoded file the draft started from, empty when there was none, on every attempt
     * @return a fresh step
     */
    TransitionStep step(TransitionCall call, Supplier<FormsResult<Map<String, @Nullable Object>>> base) {
        return new TransitionStep(guards.of(call), definition, output, new CatalogReferences(links), persons,
                call.key().id(),
                call.documentPath(), base, allocation(call.key()), stageChecks(call));
    }

    /**
     * The stage checks of a call, {@code null} when the workflow of the kind declares no stage; the completion is
     * passed on for a stage operation only.
     */
    private @Nullable StageChecks stageChecks(TransitionCall call) {
        StageChecks.@Nullable Kit kit = stageKit;
        if (kit == null) {
            return null;
        }
        if (call.stageOperation() == null) {
            return new StageChecks(kit, call.key().id(), null, Map.of());
        }
        return new StageChecks(kit, call.key().id(), call.stageOperation(), call.completion());
    }

    /**
     * Looks a stage of the workflow of the kind up by its name (GDR-FORMS-5).
     *
     * @param name the name of the stage
     * @return the stage, or empty when the workflow has no stage of that name
     */
    Optional<Stage> stage(String name) {
        return definition.stages().stages().stream().filter(stage -> stage.name().equals(name)).findFirst();
    }

    /**
     * The path of the part of a stage of a document (GDR-FORMS-3, GDR-FORMS-5).
     *
     * @param key   the document, of a per-document kind
     * @param stage the stage, whose part is a split part of the schema
     * @return the repository-relative path {@code <collection>/<ulid>/<part>.yaml}
     */
    String partPath(DocumentKey key, Stage stage) {
        return Objects.requireNonNull(layout.part(key.id(), stage.part()).value(),
                "the part of a stage is a split part and a key holds a valid name segment");
    }

    /**
     * What the step needs to allocate the running number of an entry (GDR-FORMS-9): the layout and the numbering of a
     * numbered kind, when the id of the key is the ULID of a draft that carries no running number yet.
     *
     * @param key the document or entry
     * @return the allocation, or {@code null} for a per-document kind or an entry whose key carries its number
     */
    private TransitionStep.@Nullable Allocation allocation(DocumentKey key) {
        Kind kind = definition.kind();
        @Nullable Numbering numbering = kind.numbering();
        if (numbering == null || !Ulid.isValid(key.id()) || RunningNumbers.isAssigned(kind, key)) {
            return null;
        }
        return new TransitionStep.Allocation(layout, numbering, definition.earlier(), definition.rollover());
    }
}
