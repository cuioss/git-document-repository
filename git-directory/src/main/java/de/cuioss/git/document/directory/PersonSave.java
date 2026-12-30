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
package de.cuioss.git.document.directory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.BinaryRef;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.SaveResult;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevTree;
import org.jspecify.annotations.Nullable;

/**
 * One save of a person entry onto {@code main} of the persons' repository over the attached writer: the draft of the
 * entry's edits under the key {@code persons/<pseudonym>} of the collection {@value #COLLECTION} (kind
 * {@link DocumentCollection.Kind#MAIN}, file {@code persons/<pseudonym>.yaml}), on behalf of the given {@link Caller},
 * whose pseudonym the writer resolves as the author: the pair of the first login without an address (GDR-NFR-3), the
 * administrator for a prefilled entry and an erasure, the person or an administrator for every other write; then the
 * save with a {@link SaveStep} that
 * checks the tip on every attempt and may add edits of the tip, such as an item appended to {@code erasures.yaml}.
 * Edits that change nothing on the fetched tip, for which the store calls no step, are checked against that tip before
 * any draft is written, so an unchanged save never skips the check; so are edits whose form merged with the edits the
 * check adds changes nothing, which then write no draft either. A tip that holds them only after the fetch of the save
 * itself is left to the store, which writes no commit for a tree the tip already holds.
 * <p>
 * A save commits only what its own edits and its step change. Its first run discards the author's draft of the entry
 * before it writes its own ({@link StoreWriter#discardDraft}), so a draft a failed or refused save left behind, also one
 * of a process that ended before it settled it, never adds a path to it, such as the deletion of an image file. The
 * draft is then written only where none exists ({@link StoreWriter#newDraft}): one another writer of the same author
 * and entry adds between the discard and the write is kept, and the save ends as a conflict.
 * <p>
 * The store calls no step for a draft it finds without changes against the tip of the attempt, which a draft can be
 * when {@code main} took the same content after the draft was written. The store deletes that draft, and the save runs
 * once more, so a save that is reported as saved has run its check. The second run discards nothing: a draft another
 * writer added between the two runs is kept, and the save ends as a conflict.
 * <p>
 * A step that refuses records its {@link Reason} in itself, since a {@link SaveStep.Refusal} carries no text, and the
 * save maps it to {@link Result.Refused}.
 * <p>
 * A save that ends before {@code StoreWriter.newDraft} writes the draft leaves none: a failed read of the local tip, an
 * end decided for unchanged edits on the fetched tip (a failed fetch or read, a refusal, or a save with nothing to
 * write), a failed resolution of the author, or a draft write that fails itself. A save the step refused, or the store
 * ended otherwise, after the draft was written leaves that draft unchanged in the clone, never pushed: the store
 * schedules no expiry, so it stays until the application calls {@link StoreWriter#expireDrafts} and the draft is
 * unchanged for {@code drafts.expiry} (GDR-STORE-7), or until a later save of the same key by the same pseudonym
 * discards it before writing its own. A successful save deletes its draft. The clone is the
 * writer's own, {@link StoreWriter#repository()}, which the public {@code attach} of {@link GitPersonDirectory}
 * checks.
 */
final class PersonSave {

    /** The name of the collection of the person entries. */
    static final String COLLECTION = "persons";

    /** The collection of the person entries, saved onto {@code main}. */
    static final DocumentCollection PERSONS = new DocumentCollection(COLLECTION, DocumentCollection.Kind.MAIN);

    private PersonSave() {
    }

    /** Why a step refused an attempt. */
    enum Reason {

        /** Another entry on the tip holds the subject hash. */
        SUBJECT_HASH_BOUND,

        /**
         * The chosen entry cannot take the pair: for a bind or a save of a prefilled entry, it is bound on the tip; for
         * a create, the tip holds an entry file under the drawn pseudonym, bound or not, which a new entry never
         * overwrites. A first login maps it to {@code DirectoryOutcome.NOT_BINDABLE}; {@link #ENTRY_EXISTS} is the
         * reason of {@code saveUnbound} for the same state.
         */
        ENTRY_BOUND,

        /** The chosen entry holds none of the entered memberships. */
        NO_MATCHING_MEMBERSHIP,

        /** The chosen entry is missing on the tip. */
        ENTRY_MISSING,

        /** The file of the chosen entry on the tip does not read, so what it holds cannot be told. */
        ENTRY_UNREADABLE,

        /** An entry file on the tip that does not read holds the subject hash of the pair. */
        PAIR_UNREADABLE,

        /** The tip holds an entry under the pseudonym of a new entry already. */
        ENTRY_EXISTS,

        /** {@code erasures.yaml} on the tip records the pseudonym of a new entry, which is never written again. */
        PSEUDONYM_ERASED,

        /** The entry to confirm, or the bound entry to change, is unbound on the tip. */
        ENTRY_UNBOUND,

        /**
         * The entry file with the written keys and the keys it keeps would be larger than
         * {@value DirectoryYaml#MAX_FILE_BYTES} bytes, which the reading leaves out.
         */
        ENTRY_TOO_LARGE,

        /**
         * The entry file cannot be edited line by line, and its rewrite in the canonical form would drop a further key
         * or a comment the file holds beyond the keys the write owns.
         */
        ENTRY_NOT_EDITABLE,

        /**
         * A new entry file would bring the entry files on the tip above {@value PersonIndex#MAX_ENTRY_FILES}, which the
         * reading refuses whole, so that the directory would stop reading.
         */
        TOO_MANY_ENTRIES,

        /**
         * {@code erasures.yaml} on the tip holds neither a block sequence nor the empty flow sequence {@code []} at its
         * root, or a directory, a submodule or a symbolic link lies at its path, so no item can be appended.
         */
        ERASURES_NOT_A_SEQUENCE,

        /**
         * {@code erasures.yaml} with the item would be larger than {@value DirectoryYaml#MAX_FILE_BYTES} bytes, which the
         * reading leaves out whole, so that every former member would stop resolving.
         */
        ERASURES_TOO_LARGE,

        /**
         * {@code erasures.yaml} on the tip does not read as a sequence, or what lies at its path is no file, so whether
         * it records the pseudonym of a new entry cannot be told.
         */
        ERASURES_UNREADABLE,

        /**
         * A contact the write sets breaks a rule of {@link Contacts} against the communication types the catalogs
         * publish at the attempt, the contacts the entry holds on the tip counting as kept: a type the catalog no
         * longer holds or retired meanwhile, for example.
         */
        CONTACTS_REFUSED,

        /**
         * The write sets contacts while the catalogs that hold the communication types are detached or stale at the
         * attempt, so the contacts cannot be checked.
         */
        CONTACTS_UNAVAILABLE,

        /**
         * A tag the write sets breaks a rule of {@link PersonTags} against the tag catalogs the catalogs publish at
         * the attempt, the tags the entry stores on the tip counting as kept: a tag retired or removed meanwhile, for
         * example.
         */
        TAGS_REFUSED,

        /**
         * The write sets tags while the catalogs are detached or stale, or the catalog of a tag is unreadable, at the
         * attempt, so the tags cannot be checked.
         */
        TAGS_UNAVAILABLE,

        /**
         * The pseudonym of the author names no bound entry on the tip, so the author is neither the pair of the entry
         * written nor a bound administrator.
         */
        AUTHOR_NOT_BOUND,

        /**
         * The initials a write chose for an entry are held by another current member on the tip of the attempt, so two
         * concurrent writes never end with the same initials (GDR-DIR-18); an assignment the write makes itself is
         * made anew on the tip instead and never refused for this reason.
         */
        INITIALS_TAKEN
    }

    /**
     * The edit of an erasure that appends its item to {@code erasures.yaml} of the tip of the attempt: the file is read
     * on every attempt and the earlier items are kept byte for byte, so two erasures saved one after the other, a
     * concurrent one re-applied included, never overwrite each other. The appended file stays within the bound
     * {@value DirectoryYaml#MAX_FILE_BYTES} of the reading, so it always reads. The size of the file on the tip is asked
     * before its content is read, so a file larger than the bound, also one beyond the read limit of the store, is the
     * refusal {@link Reason#ERASURES_TOO_LARGE} and never a failed read.
     *
     * @param tip  the view of the tip of the attempt
     * @param item the item, as {@link PersonYaml#erasureItem} emits it
     * @return the decision: the edit of {@code erasures.yaml}, or the refusal {@link Reason#ERASURES_TOO_LARGE} or
     *         {@link Reason#ERASURES_NOT_A_SEQUENCE}
     */
    static Decision appendErasure(TipView tip, byte[] item) {
        if (tip.holdsNoFileAt(PersonIndex.ERASURES)) {
            // without this the path reads as missing, and the item would replace what lies there
            return new Refuse(Reason.ERASURES_NOT_A_SEQUENCE, null);
        }
        if (tip.size(PersonIndex.ERASURES).orElse(0) > DirectoryYaml.MAX_FILE_BYTES) {
            return new Refuse(Reason.ERASURES_TOO_LARGE, null);
        }
        byte @Nullable [] erasures = tip.content(PersonIndex.ERASURES).orElse(null);
        if (erasures != null && erasures.length > DirectoryYaml.MAX_FILE_BYTES) {
            return new Refuse(Reason.ERASURES_TOO_LARGE, null);
        }
        byte @Nullable [] appended = PersonYaml.appendErasure(erasures, item);
        if (appended == null) {
            return new Refuse(Reason.ERASURES_NOT_A_SEQUENCE, null);
        }
        if (appended.length > DirectoryYaml.MAX_FILE_BYTES) {
            return new Refuse(Reason.ERASURES_TOO_LARGE, null);
        }
        return new Proceed(List.of(new GitTreeEdit.Put(PersonIndex.ERASURES, appended)));
    }

    /** What the check of a save decides about one attempt. */
    sealed interface Decision permits Proceed, Refuse {
    }

    /**
     * The attempt goes ahead with further edits of the tip.
     *
     * @param edits the edits added to the save commit, possibly none
     */
    record Proceed(List<GitTreeEdit> edits) implements Decision {

        Proceed {
            edits = List.copyOf(edits);
        }
    }

    /**
     * The attempt is refused.
     *
     * @param reason the reason
     * @param holder the pseudonym of the entry holding the subject hash for {@link Reason#SUBJECT_HASH_BOUND}, else
     *               {@code null}
     */
    record Refuse(Reason reason, @Nullable String holder) implements Decision {
    }

    /** The check of a save on one attempt, given the view of its tip. */
    @FunctionalInterface
    interface Check {

        /**
         * Decides about one attempt.
         *
         * @param tip the view of the tip of the attempt
         * @return the decision
         */
        Decision decide(TipView tip);
    }

    /** The result of a save. */
    sealed interface Result permits Saved, Refused, Failed {
    }

    /**
     * The save is on the remote, or the edits change nothing on the fetched tip and the check accepted that tip.
     *
     * @param commitId the full id of the commit {@code main} points at
     * @param written  whether the save wrote a commit; {@code false} for edits that change nothing
     */
    record Saved(String commitId, boolean written) implements Result {
    }

    /**
     * The check refused the save; nothing was pushed.
     *
     * @param reason the reason
     * @param holder the pseudonym of the entry holding the subject hash for {@link Reason#SUBJECT_HASH_BOUND}
     */
    record Refused(Reason reason, @Nullable String holder) implements Result {
    }

    /**
     * The save failed or conflicted; nothing was pushed.
     *
     * @param result the non-success of the store
     */
    record Failed(StoreResult<?> result) implements Result {
    }

    /**
     * Saves the edits of the entry of a pseudonym.
     * <p>
     * The store calls no step for a draft without changes, so edits that change nothing on the tip of {@code main} of
     * the clone, by themselves or merged with the edits the check adds on that tip, are checked here instead: the clone
     * is fetched, and when the edits still change nothing on the fetched
     * tip, the check runs on that tip, its refusal ends the save as {@link Refused} and its acceptance as
     * {@link Saved} with no commit written; edits the check adds that would change the tip are saved with the draft's.
     * Otherwise the draft is saved, its step checking the tip of every attempt. An end decided on the fetched tip
     * checks the attestation first ({@link StoreWriter#checkAttestation}), as the writer does for a save it takes.
     * <p>
     * The first run discards the author's draft of the entry before it writes its draft
     * ({@link StoreWriter#discardDraft}), so a draft a failed or refused save left behind adds nothing to this save; a
     * discard that fails ends the save as {@link Failed} with nothing written. The draft is written only where none
     * exists ({@link StoreWriter#newDraft}): a draft another writer of the same author and entry adds meanwhile is kept
     * as it is and ends the save as the passed-on {@link GitOutcome#CONFLICT}. When the store finds no change in the
     * draft against the tip of the attempt, because {@code main} took the same content meanwhile, it calls no step and
     * deletes the draft, and the save runs once more. That run discards nothing and writes its draft only where none
     * exists, so a draft it finds is another writer's, kept and ending the save as the passed-on
     * {@link GitOutcome#CONFLICT}, as does a second run that ends the same way.
     *
     * @param writer      the attached writer of the persons' repository
     * @param clone       the bare clone of the writer, whose {@code main} the check of unchanged edits reads
     * @param caller      the caller of the commit, whose pseudonym the writer resolves as its author and
     *                    {@code Actor}: the pair of the first login for {@code create} and {@code bind}, otherwise the
     *                    author the operation was given, the person or an administrator
     * @param pseudonym   the pseudonym of the entry, the key of the draft
     * @param attestation what the application attests about the caller
     * @param edits       the edits of the draft, at least one
     * @param message     the commit message, naming no value of the entry
     * @param index       the published index, whose parsed entries the step reuses for unchanged files; may be
     *                    {@code null}
     * @param check       the check of every attempt
     * @return the result
     */
    // the nine arguments are the independent inputs of one save of the store, none derived from another
    @SuppressWarnings("java:S107")
    static Result save(StoreWriter writer, Repository clone, Caller caller, String pseudonym, Attestation attestation,
            List<GitTreeEdit> edits, String message, @Nullable PersonIndex index, Check check) {
        return save(writer, clone, caller, pseudonym, attestation, edits, Uploads.NONE, message, index, check);
    }

    /**
     * The uploads of the puts by blob id of a save, made by the writer when a run of the save writes its draft.
     * <p>
     * A draft consumes the uploads it is written with, so every run that writes a draft asks for uploads of its own: the
     * second run of a save, which follows a draft the store found unchanged and deleted, writes its draft with new
     * uploads, never with the consumed ones. A save that ends before it writes a draft, because its edits change nothing
     * on the fetched tip, a check refused or a read failed, makes no upload, so it leaves no upload reference behind.
     */
    @FunctionalInterface
    interface Uploads {

        /** No uploads, for a save without puts by blob id. */
        Uploads NONE = () -> StoreResult.ok(Map.of());

        /**
         * Uploads the content of every put by blob id of the save.
         *
         * @return {@link StoreOutcome#OK} with the upload per path of every {@link GitTreeEdit.PutBlob} among the edits,
         *         each of the blob id the put names; or the non-success of an upload, which ends the run with nothing
         *         written
         */
        StoreResult<Map<String, BinaryRef>> upload();
    }

    /**
     * Saves the edits of the entry of a pseudonym with uploads of the writer, as
     * {@link #save(StoreWriter, Repository, Caller, String, Attestation, List, String, PersonIndex, Check)} does.
     * <p>
     * Every {@link GitTreeEdit.PutBlob} among the edits puts the upload made for its path, by the blob id of the
     * uploaded content: it is compared by that id with the file the tip holds at the path, so putting the blob the tip
     * holds there already changes nothing, and the draft is written with the binaries
     * ({@link de.cuioss.git.document.store.Binaries#draft}) instead of the put, which the store accepts from its own
     * uploads only. The uploads are made right before each draft is written, which consumes them, so the second run of
     * the save writes its draft with uploads of its own ({@link Uploads}).
     *
     * @param uploads the uploads of every {@link GitTreeEdit.PutBlob} among the edits, made for each draft written;
     *                {@link Uploads#NONE} for a save without one
     * @return the result, or the passed-on non-success of an upload as {@link Failed}
     * @see #save(StoreWriter, Repository, Caller, String, Attestation, List, String, PersonIndex, Check)
     */
    // the ten arguments are the independent inputs of one save of the store, none derived from another
    @SuppressWarnings("java:S107")
    static Result save(StoreWriter writer, Repository clone, Caller caller, String pseudonym, Attestation attestation,
            List<GitTreeEdit> edits, Uploads uploads, String message, @Nullable PersonIndex index, Check check) {
        Objects.requireNonNull(uploads, "uploads");
        Function<Target, Optional<Result>> run = target -> run(target, caller, pseudonym, attestation,
                new Changes(edits, uploads), message, index, check);
        return run.apply(new Target(writer, clone, true))
                .or(() -> run.apply(new Target(writer, clone, false)))
                .orElseGet(() -> new Failed(StoreResult.passOn(GitResult.of(GitOutcome.CONFLICT,
                        MainTip.MAIN + ": the draft of the entry changed during the save"))));
    }

    /**
     * One run of a save: the check of unchanged edits, else the save of their draft.
     *
     * @return the result, or empty when the store found the draft unchanged and asked no check
     */
    // the eight arguments are the independent inputs of one save of the store, none derived from another
    @SuppressWarnings("java:S107")
    private static Optional<Result> run(Target target, Caller caller, String pseudonym, Attestation attestation,
            Changes changes, String message, @Nullable PersonIndex index, Check check) {
        List<GitTreeEdit> edits = changes.edits();
        List<GitTreeEdit> draftEdits = edits;
        try {
            StoreResult<MainTip> local = MainTip.read(target.repository(), PersonIndex.SCOPE);
            if (!local.isOk()) {
                return Optional.of(new Failed(local));
            }
            if (unchangedOn(Objects.requireNonNull(local.value()), edits, index, check)) {
                Unchanged unchanged = onFetchedTip(target.writer(), target.repository(), attestation, edits, index,
                        check);
                Result ended = unchanged.result();
                if (ended != null) {
                    return Optional.of(ended);
                }
                draftEdits = unchanged.edits();
            }
        } catch (IOException | UncheckedIOException e) {
            return Optional.of(new Failed(StoreResult.passOn(GitResult.of(GitOutcome.FAILED,
                    MainTip.MAIN + ": " + e.getClass().getSimpleName()))));
        }
        return saveDraft(target, caller, pseudonym, attestation, new Changes(draftEdits, changes.uploads()), message,
                index, check);
    }

    /**
     * The edits of a save and the uploads of its puts by blob id.
     *
     * @param edits   the edits, a {@link GitTreeEdit.PutBlob} among them naming the blob id of an upload
     * @param uploads the uploads of every {@link GitTreeEdit.PutBlob}, made for each draft written
     */
    private record Changes(List<GitTreeEdit> edits, Uploads uploads) {

        Changes {
            edits = List.copyOf(edits);
        }

        /** The edits the draft is written with: every edit but the puts by blob id, which the binaries put. */
        List<GitTreeEdit> drafted() {
            return edits.stream().filter(edit -> !(edit instanceof GitTreeEdit.PutBlob)).toList();
        }

        /** Whether the edits hold a put by blob id, so the draft is written with uploads. */
        boolean uploading() {
            return edits.stream().anyMatch(GitTreeEdit.PutBlob.class::isInstance);
        }
    }

    /**
     * The writer a save goes through and its bare clone, which holds the tip of every attempt.
     *
     * @param writer     the attached writer
     * @param repository the bare clone of the writer
     * @param firstRun   whether the run discards the author's draft of the entry before it writes its own: the first
     *                   run, which so drops a draft an earlier save left behind; the second run follows a save that
     *                   settled the draft of the first, so a draft it finds is another writer's and is kept
     */
    private record Target(StoreWriter writer, Repository repository, boolean firstRun) {
    }

    /**
     * Handles edits that change nothing on the tip of the clone: fetches, and when the edits still change nothing on
     * the fetched tip, runs the check on that tip.
     *
     * @return the result that ends the save, or none with the edits of the draft: those given, or those merged with
     *         the edits the check added
     * @throws IOException if a blob cannot be read
     */
    private static Unchanged onFetchedTip(StoreWriter writer, Repository clone, Attestation attestation,
            List<GitTreeEdit> edits, @Nullable PersonIndex index, Check check) throws IOException {
        StoreResult<?> fetched = writer.fetchFor(MainTip.MAIN::equals);
        if (!fetched.isOk()) {
            return new Unchanged(new Failed(fetched), edits);
        }
        StoreResult<MainTip> read = MainTip.read(clone, PersonIndex.SCOPE);
        if (!read.isOk()) {
            return new Unchanged(new Failed(read), edits);
        }
        MainTip tip = Objects.requireNonNull(read.value());
        String commitId = tip.commitId();
        if (commitId == null || !unchangedOn(tip, edits, index, check)) {
            return new Unchanged(null, edits);
        }
        // an end decided here never reaches the writer, which checks the attestation of every save it takes
        StoreResult<Void> attested = writer.checkAttestation(attestation);
        if (!attested.isOk()) {
            return new Unchanged(new Failed(attested), edits);
        }
        Decision decision = check.decide(TipView.of(tip, index));
        if (decision instanceof Refuse(Reason reason, String holder)) {
            return new Unchanged(new Refused(reason, holder), edits);
        }
        List<GitTreeEdit> checked = merged(edits, ((Proceed) decision).edits());
        if (changesNothing(tip, checked)) {
            return new Unchanged(new Saved(commitId, false), edits);
        }
        return new Unchanged(null, checked);
    }

    /**
     * Tells whether a save would change nothing on a tip: its edits change nothing, or the check accepts the tip and
     * the edits merged with those it adds change nothing. The second case is a canonical put whose content differs
     * from an entry file an operator extended, while the check writes the owned keys into that file in place and so
     * leaves it as it is; such a save writes no draft and no commit. A refusal of the check is not decided here: the
     * draft's edits change something, so the store's step decides it on every attempt.
     *
     * @throws IOException if a blob of the tip cannot be read
     */
    private static boolean unchangedOn(MainTip tip, List<GitTreeEdit> edits, @Nullable PersonIndex index,
            Check check) throws IOException {
        if (changesNothing(tip, edits)) {
            return true;
        }
        return check.decide(TipView.of(tip, index)) instanceof Proceed(List<GitTreeEdit> added)
                && changesNothing(tip, merged(edits, added));
    }

    /**
     * What {@link #onFetchedTip} decides about edits that change nothing on the tip of the clone.
     *
     * @param result the result that ends the save, or {@code null} when the draft is to be saved
     * @param edits  the edits of the draft
     */
    private record Unchanged(@Nullable Result result, List<GitTreeEdit> edits) {
    }

    /**
     * Saves the draft of the edits, its step checking the tip of every attempt.
     *
     * @return the result, or empty when the store found the draft unchanged and asked no check
     */
    // the eight arguments are the independent inputs of one save of the store, none derived from another
    @SuppressWarnings("java:S107")
    private static Optional<Result> saveDraft(Target target, Caller caller, String pseudonym, Attestation attestation,
            Changes changes, String message, @Nullable PersonIndex index, Check check) {
        var key = new DocumentKey(PERSONS, pseudonym);
        StoreWriter writer = target.writer();
        // the draft and the save are authored by the pseudonym resolved here: a binding published between them ends
        // the save as the store's identity conflict instead of looking for the draft under another pseudonym
        StoreResult<String> author = writer.pseudonym(caller);
        if (!author.isOk()) {
            return Optional.of(new Failed(author));
        }
        Caller expecting = caller.expecting(Objects.requireNonNull(author.value()));
        StoreResult<String> drafted = draft(writer, target.firstRun(), expecting, key, changes, message);
        if (!drafted.isOk()) {
            return Optional.of(new Failed(drafted));
        }
        var step = new Step(check, index, target.repository());
        SaveResult saved = writer.save(expecting, attestation, key, Map.of(), message, step);
        return switch (saved) {
            case SaveResult.Saved _ when !step.applied -> Optional.empty();
            case SaveResult.Saved(String commitId) -> Optional.of(new Saved(commitId, step.wrote(commitId)));
            case SaveResult.NotSaved notSaved when notSaved.outcome() == StoreOutcome.REFUSED
                    && step.refusal() instanceof Refuse(Reason reason, String holder) ->
                Optional.of(new Refused(reason, holder));
            default -> Optional.of(new Failed(saved.toResult()));
        };
    }

    /**
     * Writes the draft of a save where none exists ({@link StoreWriter#newDraft}): when the edits hold a put by blob
     * id, with uploads made for this draft in place of those puts, else with the edits. The first run discards the
     * author's draft of the entry before ({@link StoreWriter#discardDraft}), so a draft an earlier save left behind,
     * also one of a process that ended before it settled it, adds none of its paths to this save.
     *
     * @return the result of the draft, or the non-success of the discard or of the uploads with nothing written
     */
    private static StoreResult<String> draft(StoreWriter writer, boolean firstRun, Caller expecting,
            DocumentKey key, Changes changes, String message) {
        if (firstRun) {
            StoreResult<Void> discarded = writer.discardDraft(expecting, key);
            if (!discarded.isOk()) {
                return new StoreResult<>(discarded.outcome(), null, discarded.detail());
            }
        }
        if (!changes.uploading()) {
            return writer.newDraft(expecting, key, changes.edits(), message);
        }
        StoreResult<Map<String, BinaryRef>> uploaded = changes.uploads().upload();
        if (!uploaded.isOk()) {
            return new StoreResult<>(uploaded.outcome(), null, uploaded.detail());
        }
        Map<String, BinaryRef> binaries = Objects.requireNonNull(uploaded.value());
        return writer.binaries().newDraft(expecting, key, changes.drafted(), binaries, message);
    }

    /**
     * Tells whether edits change nothing on a tip: every put sets a file the tip holds to the content it holds, every
     * put by blob id sets a file the tip holds to the blob it holds with the mode it holds, compared by the blob id
     * without reading the blob, and every delete names a path the tip holds no file at.
     */
    private static boolean changesNothing(MainTip tip, List<GitTreeEdit> edits) throws IOException {
        for (GitTreeEdit edit : edits) {
            boolean unchanged = switch (edit) {
                // for a put of content, an entry file, the mode is not compared: an unchanged content keeps the file
                case GitTreeEdit.Put(String path, byte[] content, _) -> tip.has(path)
                        && tip.content(path).map(held -> Arrays.equals(held, content)).orElse(false);
                // the same blob at the path is the same content: putting it again is no change
                // and of the same mode: a symbolic link to the bytes of an image is no image file, so it is replaced
                case GitTreeEdit.PutBlob(String path, String blobId, GitTreeEdit.Mode mode) ->
                    blobId.equals(blobIdOn(tip, path)) && mode == modeOn(tip, path);
                case GitTreeEdit.Delete(String path) -> blobIdOn(tip, path) == null;
            };
            if (!unchanged) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns the blob id of a file on a tip: from the files the tip read with {@link PersonIndex#SCOPE} took, the entry
     * files and {@value PersonIndex#ERASURES}; for a path outside that scope, such as an image file
     * {@code persons/<pseudonym>.<format>}, which the scope never takes, from the tree of the tip commit, without
     * reading the blob.
     *
     * @return the full blob id, or {@code null} when the tip holds no file at the path
     * @throws UncheckedIOException if the commit or a tree of the tip cannot be read
     */
    private static @Nullable String blobIdOn(MainTip tip, String path) {
        String held = tip.blobId(path);
        String commitId = tip.commitId();
        if (held != null || commitId == null || PersonIndex.isEntryFile(path) || PersonIndex.ERASURES.equals(path)) {
            return held;
        }
        try (ObjectReader reader = tip.repository().newObjectReader()) {
            return TipObjects.of(reader).blobId(commitId, path);
        }
    }

    /**
     * Returns the mode of a file on a tip, read from the tree of the tip commit.
     *
     * @return the mode, or {@code null} when the tip has no commit or holds no regular file, executable file or symbolic
     *         link at the path
     * @throws UncheckedIOException if the commit or a tree of the tip cannot be read
     */
    private static GitTreeEdit.@Nullable Mode modeOn(MainTip tip, String path) {
        String commitId = tip.commitId();
        if (commitId == null) {
            return null;
        }
        try (ObjectReader reader = tip.repository().newObjectReader()) {
            return TipObjects.of(reader).mode(commitId, path);
        }
    }

    /** The edits of a draft, each replaced by the edit of the same path the check added, then the check's others. */
    private static List<GitTreeEdit> merged(List<GitTreeEdit> edits, List<GitTreeEdit> checked) {
        Map<String, GitTreeEdit> merged = new LinkedHashMap<>();
        edits.forEach(edit -> merged.put(edit.path(), edit));
        checked.forEach(edit -> merged.put(edit.path(), edit));
        return List.copyOf(merged.values());
    }

    /**
     * Returns the path of the entry file of a pseudonym.
     *
     * @param pseudonym the pseudonym
     * @return {@code persons/<pseudonym>.yaml}
     */
    static String path(String pseudonym) {
        return PersonIndex.PERSONS + pseudonym + ".yaml";
    }

    /**
     * The step of one save: runs the check on every attempt and records the refusal of the last one, the tip of the
     * last one, and whether an attempt ran at all, which the store skips for a draft without changes.
     */
    private static final class Step implements SaveStep {

        private final Check check;
        private final @Nullable PersonIndex index;
        private final Repository clone;
        private final AtomicReference<@Nullable Refuse> refusal = new AtomicReference<>();
        private volatile boolean applied;
        private volatile @Nullable String tip;

        Step(Check check, @Nullable PersonIndex index, Repository clone) {
            this.check = check;
            this.index = index;
            this.clone = clone;
        }

        @Override
        public Outcome apply(Attempt attempt) {
            applied = true;
            tip = attempt.tip();
            Decision decision;
            // one reader of the clone per attempt sizes and reads every blob the check asks about
            try (ObjectReader reader = clone.newObjectReader()) {
                decision = check.decide(TipView.of(attempt, index, TipObjects.of(reader)));
            }
            if (decision instanceof Refuse refuse) {
                refusal.set(refuse);
                return new Refusal();
            }
            refusal.set(null);
            return new Edits(((Proceed) decision).edits());
        }

        /**
         * Whether a save whose attempt ran wrote the commit it ended at: that commit is not the tip of the last
         * attempt, which the store reports for edits that leave that tip as it is.
         */
        boolean wrote(String commitId) {
            return !commitId.equals(tip);
        }

        /** The refusal of the last attempt, or {@code null} when it went ahead or none ran. */
        @Nullable
        Refuse refusal() {
            return refusal.get();
        }
    }

    /**
     * The objects of the clone a view of an attempt reads by the blob ids the attempt lists: the size of a blob, read
     * from its object header, the content of a blob, and the blob id of a file outside {@value PersonSave#COLLECTION},
     * such as {@value PersonIndex#ERASURES}, which {@link SaveStep.Attempt#tipBlobIds(String)} lists by directory only.
     * A failed read throws an {@link UncheckedIOException}, which ends the save as the store's passed-on
     * {@link GitOutcome#FAILED}.
     */
    interface TipObjects {

        /**
         * The largest blob {@link #content(String)} reads, in bytes: the bound of
         * {@link SaveStep.Attempt#tipContent(String)}, so a blob the store's view of the attempt would not read fails
         * the save as it did there.
         */
        int READ_LIMIT = 16 * 1024 * 1024;

        /**
         * Returns the size of a blob, read from its object header without loading its content.
         *
         * @param blobId the full blob id
         * @return the size in bytes
         * @throws UncheckedIOException if the object cannot be read
         */
        long size(String blobId);

        /**
         * Returns the content of a blob, found by its id without a walk of a tree.
         *
         * @param blobId the full blob id
         * @return the content
         * @throws UncheckedIOException if the object cannot be read or is larger than {@value #READ_LIMIT} bytes
         */
        byte[] content(String blobId);

        /**
         * Returns the blob id of a file of a commit.
         *
         * @param commitId the full id of the commit
         * @param path     the repository-relative path
         * @return the full blob id, or {@code null} when the commit holds no regular file, executable file or symbolic
         *         link there
         * @throws UncheckedIOException if the commit or a tree cannot be read, also when JGit cannot parse it: that
         *                              is a {@link org.eclipse.jgit.errors.CorruptObjectException} of
         *                              {@link RepositoryReader} of {@code git-core} with the JGit exception as its
         *                              cause
         */
        @Nullable
        String blobId(String commitId, String path);

        /**
         * Returns the mode of a file of a commit.
         *
         * @param commitId the full id of the commit
         * @param path     the repository-relative path
         * @return the mode, or {@code null} when the commit holds no regular file, executable file or symbolic link
         *         there
         * @throws UncheckedIOException if the commit or a tree cannot be read, also when JGit cannot parse it, as for
         *                              {@link #blobId(String, String)}
         */
        GitTreeEdit.@Nullable Mode mode(String commitId, String path);

        /**
         * Tells whether a commit holds something other than a regular or an executable file at a path.
         *
         * @param commitId the full id of the commit
         * @param path     the repository-relative path
         * @return whether a directory, a submodule or a symbolic link lies there; {@code false} for a path the commit
         *         lacks
         * @throws UncheckedIOException if the commit or a tree cannot be read, also when JGit cannot parse it, as for
         *                              {@link #blobId(String, String)}
         */
        boolean holdsNoFileAt(String commitId, String path);

        /**
         * The objects of a clone, read through one reader. The size is read with JGit 8.0.0
         * {@code ObjectReader.getObjectSize}, which opens a loader by default and which the reader of a repository on
         * disk ({@code org.eclipse.jgit.internal.storage.file.WindowCursor}) overrides to read the size without
         * inflating the content; the content is read by {@link RepositoryReader#readBlob} of {@code git-core} with the
         * limit {@value #READ_LIMIT}, which asks the size before it reads and converts a {@code LargeObjectException}
         * into a {@link org.eclipse.jgit.errors.CorruptObjectException}; the blob id of a file is found by
         * {@link RepositoryReader#findMode} and {@link RepositoryReader#findObjectId} on the tree of the commit, parsed
         * by {@link RepositoryReader#parseCommit} on a {@code RevWalk} over the same reader, so a commit or a tree JGit
         * cannot parse fails the read as a {@link org.eclipse.jgit.errors.CorruptObjectException}. The statements on
         * {@code ObjectReader} and {@code WindowCursor} are checked against the sources of {@code org.eclipse.jgit}
         * 8.0.0.202612020050-r.
         *
         * @param reader the reader of the clone, open for as long as the objects are asked
         * @return the objects
         */
        static TipObjects of(ObjectReader reader) {
            return new TipObjects() {

                @Override
                public long size(String blobId) {
                    try {
                        return reader.getObjectSize(ObjectId.fromString(blobId), Constants.OBJ_BLOB);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }

                @Override
                public byte[] content(String blobId) {
                    try {
                        return RepositoryReader.readBlob(reader, ObjectId.fromString(blobId), READ_LIMIT)
                                .orElseThrow(() -> new IOException("blob larger than " + READ_LIMIT + " bytes"));
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }

                @Override
                public boolean holdsNoFileAt(String commitId, String path) {
                    try (var walk = RepositoryReader.walk(reader)) {
                        RevTree tree = RepositoryReader.parseCommit(walk, ObjectId.fromString(commitId)).getTree();
                        return RepositoryReader.findMode(reader, path, tree)
                                .filter(found -> !FileMode.REGULAR_FILE.equals(found.getBits())
                                        && !FileMode.EXECUTABLE_FILE.equals(found.getBits()))
                                .isPresent();
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }

                @Override
                public @Nullable String blobId(String commitId, String path) {
                    try (var walk = RepositoryReader.walk(reader)) {
                        RevTree tree = RepositoryReader.parseCommit(walk, ObjectId.fromString(commitId)).getTree();
                        Optional<FileMode> mode = RepositoryReader.findMode(reader, path, tree);
                        if (mode.isEmpty() || FileMode.TREE.equals(mode.get().getBits())
                                || FileMode.GITLINK.equals(mode.get().getBits())) {
                            return null;
                        }
                        return RepositoryReader.findObjectId(reader, path, tree).map(ObjectId::name).orElse(null);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }

                @Override
                public GitTreeEdit.@Nullable Mode mode(String commitId, String path) {
                    try (var walk = RepositoryReader.walk(reader)) {
                        RevTree tree = RepositoryReader.parseCommit(walk, ObjectId.fromString(commitId)).getTree();
                        return RepositoryReader.findMode(reader, path, tree).map(found -> fileMode(found.getBits()))
                                .orElse(null);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }
            };
        }

        /** The mode of a file of the bits of a tree entry, or {@code null} for a tree, a submodule or another entry. */
        private static GitTreeEdit.@Nullable Mode fileMode(int bits) {
            if (FileMode.REGULAR_FILE.equals(bits)) {
                return GitTreeEdit.Mode.REGULAR_FILE;
            }
            if (FileMode.EXECUTABLE_FILE.equals(bits)) {
                return GitTreeEdit.Mode.EXECUTABLE_FILE;
            }
            return FileMode.SYMLINK.equals(bits) ? GitTreeEdit.Mode.SYMLINK : null;
        }
    }

    /**
     * The view of the person entries on a tip, that of one attempt of a save or the tip of {@code main} of the clone:
     * reuses what the published index parsed of a file whose blob id is unchanged, without reading, sizing or hashing
     * it, and sizes and parses only the others.
     */
    static final class TipView {

        /** Finds the blob id of a file on the tip. */
        @FunctionalInterface
        private interface BlobIds {

            /** The blob id of the file at a path, or {@code null} when the tip holds none there. */
            @Nullable
            String of(String path);
        }

        private final Function<String, Optional<byte[]>> files;
        private final Function<String, List<String>> listing;
        private final BlobIds blobIds;
        private final Predicate<String> entryFiles;
        private final Predicate<String> noFiles;
        private final ToLongFunction<String> sizes;
        private final @Nullable PersonIndex index;

        private TipView(Function<String, Optional<byte[]>> files, Function<String, List<String>> listing,
                BlobIds blobIds, Predicate<String> entryFiles, Predicate<String> noFiles, ToLongFunction<String> sizes,
                @Nullable PersonIndex index) {
            this.files = files;
            this.listing = listing;
            this.blobIds = blobIds;
            this.entryFiles = entryFiles;
            this.noFiles = noFiles;
            this.sizes = sizes;
            this.index = index;
        }

        /**
         * The view of the tip of one attempt of a save. The blob ids of the entry files come from one call of
         * {@link SaveStep.Attempt#tipBlobIds(String)} for {@value PersonSave#COLLECTION}, made the first time an entry
         * is asked about, and that of a file outside it, such as {@value PersonIndex#ERASURES}, from one lookup per
         * attempt in the objects of the clone; the candidates are those of {@link SaveStep.Attempt#paths(String)}. A
         * file whose blob id the published index parsed is answered from the index; only another file is sized, from
         * its object header. Every file read, the entry file an edit writes its keys into included, is read by that blob
         * id from the objects of the clone, never with {@link SaveStep.Attempt#tipContent(String)}, which would find it
         * with a walk of its own. As the published index, the view reads an entry only from a regular or an executable
         * file: the modes of the entry files on the tip come from one call of
         * {@link SaveStep.Attempt#tipModes(String)}, made the first time an entry is asked about, and the mode of a file
         * is looked at before the published index answers for it and before its blob is sized or parsed, so a symbolic
         * link holds no entry, no subject hash and no initials. A blob that cannot be read throws an
         * {@link UncheckedIOException} from the check that reads it.
         *
         * @param attempt the attempt
         * @param index   the published index, or {@code null}
         * @param objects the objects of the clone, which holds the tip of the attempt
         * @return the view
         */
        static TipView of(SaveStep.Attempt attempt, @Nullable PersonIndex index, TipObjects objects) {
            var ids = new AttemptBlobIds(attempt, objects);
            return new TipView(path -> Optional.ofNullable(ids.blobId(path)).map(objects::content), attempt::paths,
                    ids::blobId, ids::isFile, ids::isNoFile, objects::size, index);
        }

        /**
         * The view of the tip of {@code main} of the clone, read with {@link PersonIndex#SCOPE}. The blob id of a file
         * is {@link MainTip#blobId(String)}; the tip holds regular and executable files only, so every entry file it
         * holds is read. A blob that cannot be read throws an {@link UncheckedIOException} from the check that reads
         * it.
         *
         * @param tip   the tip
         * @param index the published index, or {@code null}
         * @return the view
         */
        static TipView of(MainTip tip, @Nullable PersonIndex index) {
            return new TipView(path -> {
                if (!tip.has(path)) {
                    return Optional.empty();
                }
                try {
                    return tip.content(path);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }, directory -> tip.files().keySet().stream().filter(path -> path.startsWith(directory + "/")).sorted()
                    .toList(), tip::blobId, path -> true, tip::holdsNoFileAt, blobId -> {
                try (ObjectReader reader = tip.repository().newObjectReader()) {
                    return TipObjects.of(reader).size(blobId);
                }
            }, index);
        }

        /**
         * Returns the size of a file on the tip, read from its object header without loading its content.
         *
         * @param path the repository-relative path
         * @return the size in bytes, or empty when the tip holds no file there
         */
        OptionalLong size(String path) {
            String blobId = blobIds.of(path);
            return blobId == null ? OptionalLong.empty() : OptionalLong.of(sizes.applyAsLong(blobId));
        }

        /**
         * Returns the content of a file on the tip.
         *
         * @param path the repository-relative path
         * @return the content, or empty when the tip holds no file there
         */
        Optional<byte[]> content(String path) {
            return files.apply(path);
        }

        /**
         * Tells whether the tip holds something other than a regular or an executable file at a path.
         *
         * @param path the path of an entry file or of {@value PersonIndex#ERASURES}
         * @return whether a directory, a submodule or a symbolic link lies there, as far as the view lists one: of the
         *         entry files that of an attempt tells a symbolic link only and that of {@code main} none
         */
        boolean holdsNoFileAt(String path) {
            return noFiles.test(path);
        }

        /**
         * Tells what {@code erasures.yaml} on the tip says about a pseudonym, as
         * {@link PersonIndex#erasure(byte[], String)} decides it; a tip without the file records none, and one with a
         * directory, a submodule or a symbolic link at its path is unreadable, as for the published index. Its size is
         * asked before its content is read, so a file larger than {@value DirectoryYaml#MAX_FILE_BYTES} bytes is
         * unreadable without being loaded.
         *
         * @param pseudonym the pseudonym
         * @return what the file says about it
         */
        PersonIndex.Erasure erasure(String pseudonym) {
            if (holdsNoFileAt(PersonIndex.ERASURES)
                    || size(PersonIndex.ERASURES).orElse(0) > DirectoryYaml.MAX_FILE_BYTES) {
                return PersonIndex.Erasure.UNREADABLE;
            }
            return content(PersonIndex.ERASURES).map(erasures -> PersonIndex.erasure(erasures, pseudonym))
                    .orElse(PersonIndex.Erasure.NOT_RECORDED);
        }

        /**
         * Returns the entry of a pseudonym on the tip.
         *
         * @param pseudonym the pseudonym
         * @return the entry, or empty when the tip holds none or one the reading leaves out, a file larger than
         *         {@value DirectoryYaml#MAX_FILE_BYTES} bytes and one that is neither a regular nor an executable file
         *         included
         */
        Optional<PersonIndex.Entry> entry(String pseudonym) {
            return reading(path(pseudonym)).map(PersonIndex.Reading::entry);
        }

        /**
         * Returns the content of the entry file of a pseudonym on the tip that {@link #entry(String)} reads, for the write
         * of its lines. A file the reading leaves out is not loaded, so one beyond the read limit of the store is
         * refused as any other that does not read.
         *
         * @param pseudonym the pseudonym
         * @return the content, or empty when {@link #entry(String)} is
         */
        Optional<byte[]> entryContent(String pseudonym) {
            return entry(pseudonym).isPresent() ? content(path(pseudonym)) : Optional.empty();
        }

        /**
         * Tells whether the entry file of a pseudonym on the tip does not read, which is not the same as a missing
         * one: {@link #entry(String)} is empty for both.
         *
         * @param pseudonym the pseudonym
         * @return whether the tip holds a regular or an executable file of that name that the reading leaves out
         */
        boolean unreadable(String pseudonym) {
            return reading(path(pseudonym)).filter(found -> found.entry() == null).isPresent();
        }

        /**
         * Tells whether an entry file on the tip that does not read holds a subject hash, a file whose name is no
         * pseudonym included.
         *
         * @param subjectHash the subject hash
         * @return whether one does
         */
        boolean unreadableHolds(String subjectHash) {
            return listing.apply(COLLECTION).stream().filter(PersonIndex::isEntryFile).map(this::reading)
                    .flatMap(Optional::stream)
                    .anyMatch(found -> found.unreadableSubjectHashes().contains(subjectHash));
        }

        /**
         * What the reading makes of an entry file on the tip: the answer of the published index for a file whose blob id
         * it read, else that of the content.
         *
         * @return the reading, or empty when the tip holds no regular or executable file at the path
         */
        private Optional<PersonIndex.Reading> reading(String path) {
            String blobId = blobIds.of(path);
            // the mode is asked before the published index answers and before the blob is sized or parsed
            if (blobId == null || !entryFiles.test(path)) {
                return Optional.empty();
            }
            PersonIndex published = index;
            Optional<PersonIndex.Reading> known = published == null ? Optional.empty()
                    : published.readingAt(path, blobId);
            if (known.isPresent()) {
                return known;
            }
            // the size is asked before the content is read, so a file beyond the read limit of the store, which the
            // reading leaves out, never fails the check
            if (sizes.applyAsLong(blobId) > DirectoryYaml.MAX_FILE_BYTES) {
                return Optional.of(PersonIndex.reading(path, null));
            }
            return files.apply(path).map(content -> PersonIndex.reading(path, content));
        }

        /**
         * Returns the pseudonym of the first entry in path order on the tip that holds a subject hash.
         *
         * @param subjectHash the subject hash
         * @return the pseudonym, or empty when no entry on the tip holds it
         */
        Optional<String> holderOf(String subjectHash) {
            return holders(subjectHash, null).map(found -> found.member().pseudonym()).findFirst();
        }

        /**
         * Returns every entry in path order on the tip, other than that of a given pseudonym, that holds a subject
         * hash: the entries a manual edit, a merge or a restore left holding the same subject hash.
         *
         * @param subjectHash the subject hash
         * @param excluded    the pseudonym whose entry is not counted
         * @return the entries, possibly none
         */
        List<PersonIndex.Entry> holdersOtherThan(String subjectHash, String excluded) {
            return holders(subjectHash, excluded).toList();
        }

        /**
         * Returns the initials the entries on the tip hold, other than the entry of a pseudonym (GDR-DIR-18): the
         * values an assignment and a chosen value must not take on this tip. Each entry is read as
         * {@link #entry(String)} reads it, so a file whose blob id the published index parsed is neither read nor
         * sized; an entry the reading leaves out holds none.
         *
         * @param excluded the pseudonym whose entry is not counted
         * @return the initials, possibly none
         */
        Set<String> initialsOtherThan(String excluded) {
            return entriesOtherThan(excluded)
                    .map(found -> found.member().initials())
                    .filter(Objects::nonNull)
                    .collect(Collectors.toUnmodifiableSet());
        }

        /**
         * The entries in path order on the tip, other than that of a pseudonym, that hold a subject hash, each as
         * {@link #entry(String)} returns it: a file whose blob id the published index parsed is neither read nor sized,
         * and of every other candidate the size is asked before its content is read, so a file larger than
         * {@value DirectoryYaml#MAX_FILE_BYTES} bytes, which the reading leaves out, is skipped and one beyond the read
         * limit of the store never fails the check.
         */
        private Stream<PersonIndex.Entry> holders(String subjectHash, @Nullable String excluded) {
            return entriesOtherThan(excluded).filter(found -> subjectHash.equals(found.subjectHash()));
        }

        /**
         * The entries in path order on the tip other than that of a pseudonym, each as {@link #entry(String)} returns
         * it; an entry file whose name is no pseudonym or that the reading leaves out is skipped.
         */
        private Stream<PersonIndex.Entry> entriesOtherThan(@Nullable String excluded) {
            return listing.apply(COLLECTION).stream()
                    .filter(PersonIndex::isEntryFile)
                    .map(path -> path.substring(PersonIndex.PERSONS.length(), path.length() - ".yaml".length()))
                    .filter(pseudonym -> !pseudonym.equals(excluded) && Pseudonyms.isValid(pseudonym))
                    .map(this::entry)
                    .flatMap(Optional::stream);
        }

        /**
         * Returns the number of entry files on the tip, the files the reading counts against
         * {@value PersonIndex#MAX_ENTRY_FILES}: a regular or an executable file, never a symbolic link. In the view of
         * an attempt a file the tip holds as a symbolic link is not counted, one the draft adds is.
         *
         * @return the number of files {@code <name>.yaml} directly below {@value PersonIndex#PERSONS}, those the tip
         *         holds as a symbolic link or another non-file left out
         */
        int entryFileCount() {
            return (int) listing.apply(COLLECTION).stream()
                    .filter(PersonIndex::isEntryFile)
                    .filter(path -> !noFiles.test(path))
                    .count();
        }

        /**
         * Returns the files on the tip named after a pseudonym directly below {@value PersonIndex#PERSONS}: every file
         * {@code persons/<pseudonym>.<extension>}, the entry file and its image files among them, also a file of an
         * extension the module never writes, such as an image a manual edit stored as {@code .jpg}. The view of an
         * attempt lists the tree the draft's changes produce on the tip, so a file the draft deletes is not listed; the
         * view of the tip of {@code main} of the clone lists only the files read with {@link PersonIndex#SCOPE}.
         *
         * @param pseudonym the pseudonym
         * @return the paths, sorted, possibly none
         */
        List<String> filesOf(String pseudonym) {
            String prefix = PersonIndex.PERSONS + pseudonym + ".";
            return listing.apply(COLLECTION).stream()
                    .filter(path -> path.startsWith(prefix) && path.indexOf('/', prefix.length()) < 0)
                    .sorted()
                    .toList();
        }
    }

    /**
     * The tip blob ids of one attempt: those of the entry files from one call of
     * {@link SaveStep.Attempt#tipBlobIds(String)} for {@value PersonSave#COLLECTION}, made on the first ask; that of a
     * file outside it from the objects of the clone, looked up once per path; and the modes of the entry files from one
     * call of {@link SaveStep.Attempt#tipModes(String)}, also made on the first ask.
     */
    private static final class AttemptBlobIds {

        private final SaveStep.Attempt attempt;
        private final TipObjects objects;
        private final Map<String, Optional<String>> others = new HashMap<>();
        private @Nullable Map<String, String> entries;
        private @Nullable Map<String, GitTreeEdit.Mode> modes;

        AttemptBlobIds(SaveStep.Attempt attempt, TipObjects objects) {
            this.attempt = attempt;
            this.objects = objects;
        }

        /** The blob id of a file on the tip of the attempt, or {@code null} when the tip holds none there. */
        @Nullable
        String blobId(String path) {
            if (path.startsWith(PersonIndex.PERSONS)) {
                Map<String, String> listed = entries;
                if (listed == null) {
                    listed = attempt.tipBlobIds(COLLECTION);
                    entries = listed;
                }
                return listed.get(path);
            }
            String tip = attempt.tip();
            if (tip == null) {
                return null;
            }
            // computeIfAbsent records no null, so a file the tip lacks is remembered as an empty value
            return others.computeIfAbsent(path, asked -> Optional.ofNullable(objects.blobId(tip, asked))).orElse(null);
        }

        /**
         * Whether the tip of the attempt holds an entry file at a path as a regular or an executable file, as the
         * published index reads them; a symbolic link and a path the tip lacks are not. The modes come from one call of
         * {@link SaveStep.Attempt#tipModes(String)} for {@value PersonSave#COLLECTION}, made on the first ask, which
         * walks the trees once and reads no blob.
         */
        boolean isFile(String path) {
            GitTreeEdit.Mode mode = tipModes().get(path);
            return mode == GitTreeEdit.Mode.REGULAR_FILE || mode == GitTreeEdit.Mode.EXECUTABLE_FILE;
        }

        /**
         * Whether the tip of the attempt holds a path as something other than a regular or an executable file, a symbolic
         * link for one: the reading of {@code main} leaves such a file out. A path the tip lacks, one the draft adds,
         * is not. A path outside {@value PersonSave#COLLECTION}, such as {@value PersonIndex#ERASURES}, is looked up in
         * the objects of the clone, a directory and a submodule there included.
         */
        boolean isNoFile(String path) {
            if (!path.startsWith(PersonIndex.PERSONS)) {
                String tip = attempt.tip();
                return tip != null && objects.holdsNoFileAt(tip, path);
            }
            return tipModes().containsKey(path) && !isFile(path);
        }

        private Map<String, GitTreeEdit.Mode> tipModes() {
            Map<String, GitTreeEdit.Mode> listed = modes;
            if (listed == null) {
                listed = attempt.tipModes(COLLECTION);
                modes = listed;
            }
            return listed;
        }
    }
}
