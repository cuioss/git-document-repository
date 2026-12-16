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
package de.cuioss.git.document.store;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;


import de.cuioss.git.document.core.GitCommitMetadata;
import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.InCoreWriter;
import de.cuioss.git.document.core.ReferenceUpdater;
import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.core.RepositoryOperations.PushInput;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.core.RepositoryReader.PathChange;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.LargeObjectException;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * The explicit save of one bare clone (GDR-STORE-3, GDR-STORE-4, GDR-STORE-5, GDR-STORE-8): the draft's changes
 * applied onto the remote tip of the target branch as one commit, pushed with lease.
 * <p>
 * A save runs under the shared side of the clone's maintenance lock and under the lock of its draft reference, and
 * each of its attempts under the clone's transport lock ({@link RepositoryGuard}). The draft lock serialises the saves
 * of one draft within the process: a save reads the draft tip and its applied-draft reference only after every
 * earlier save of that draft has settled, so it never applies again the changes an earlier save applied; a failed
 * write of the applied-draft reference for a kept draft is outside that guarantee (see {@code setApplied}). The save
 * reads the draft tip once, and every attempt applies that draft commit, so a draft written during the save is not
 * applied with the expectations and the message of this save. An attempt fetches through the {@link BranchHold} of the
 * clone, with the reference specifications {@link StoreReferences#FETCH_REF_SPECS}, passed explicitly, and the
 * credentials of the technical user, pruning every reference below {@code refs/fetched/heads/}, {@code refs/tags/} and
 * {@code refs/notes/} the remote deleted, and below {@code refs/heads/}: JGit 7.8.1 {@code Transport.fetch} adds, for
 * each given specification, the first configured one with a destination whose source equals the given one's, here
 * one of the clone's {@code remote.origin.fetch} specifications, which write nothing a given one matched first, and
 * prunes the destinations of all of them. None of
 * them reaches a draft or an applied-draft reference, so neither is ever pruned. The hold then moves every branch of the clone to its checked tip (GDR-STORE-26); a
 * target branch held before a commit outside the paths of its key ends the save as {@link StoreOutcome#REFUSED} with
 * the detail {@code <target>}{@value BranchHold#HELD_BEFORE}{@code <commit id>}, nothing written or pushed, since its
 * local tip is no lease the remote would accept. It takes the local tip of the target branch as the base; a target branch that does not exist (any more) starts at the local tip of {@code main} (else at
 * nothing, so the commit is a root commit) and is pushed against the zero-id lease, which expects the remote branch to
 * be absent. The changes of the draft are the paths changed since the draft commit a former save applied
 * ({@link StoreReferences#APPLIED}), when the draft descends from it; otherwise between the merge base of draft tip
 * and base ({@code RevFilter.MERGE_BASE}) and the draft tip ({@link RepositoryReader#changes}); without a merge base
 * every entry of the draft tree but a directory is a change, a symbolic link and a gitlink included. Every changed path with an expected blob id is checked against the base, the
 * zero id expecting the path to be absent there, and every written path that would turn a file of the base into a
 * directory, or replace a directory of the base holding a file the draft did not change, is checked for that overlap;
 * every differing or overlapping path is a conflict: nothing is pushed, draft and target branch stay as they are.
 * Otherwise one commit with the base as its only parent and the changes as its edits is written through
 * {@link InCoreWriter}, with the author and committer of {@link CommitIdentities}, the caller's message followed by the
 * {@link IdentityTrailers} of the author's pseudonym and the checked trailers of the caller's {@link Attestation}
 * (GDR-STORE-13), and signed through
 * {@link CommitSignatures} (GDR-STORE-12), and pushed to the target with the lease of the base. Before the push the
 * written commit is checked by {@link BranchHold#beforePush}: a commit outside the paths the allowed signers list for
 * the store's own key, or one above {@link #BLOB_LIMIT} while a key is restricted, ends the save as
 * {@link StoreOutcome#REFUSED} with the detail
 * {@code <target>}{@value BranchHold#OUTSIDE_OWN_PATHS}, and a commit whose history the allowed signers, changed since the
 * last hold, would hold, with {@code <target>}{@value BranchHold#HELD_BEFORE}{@code <offending commit id>}; each with
 * nothing pushed, no reference moved and the draft kept, and a
 * configured allowed-signers file that cannot be read with the result of {@link AllowedSigners#from}. A blank message is
 * replaced by the subject {@code Save <collection>/<id>} ({@link #defaultSubject}), so the trailers never become the
 * subject; a message whose first paragraph is the subject of a finalize of the document
 * ({@link DocumentFinalization#isFinalizeSubject}), and on a save onto {@code main}, where every version commit lands,
 * one with the form of a finalize subject of any document ({@link DocumentFinalization#isAnyFinalizeSubject}), is
 * {@link StoreOutcome#MALFORMED} with the detail {@value #FINALIZE_SUBJECT}, so the recovery of a finalize never takes
 * a save commit for a version commit. A message with a line that starts with {@code ---}, which
 * {@code git interpret-trailers} reads as the end of the message, is {@link StoreOutcome#MALFORMED} with the detail
 * {@value IdentityTrailers#MESSAGE_DIVIDER} ({@link IdentityTrailers#checkMessage}), before anything is read or
 * written. The signing is prepared
 * at most once per save, by the first attempt that writes a commit, and re-used by the later attempts, so the public
 * key is fetched once and a save of an unchanged draft never asks the source; a source that refuses or cannot be
 * reached ends the save with {@link StoreOutcome#REFUSED} or {@link StoreOutcome#UNAVAILABLE} before anything is
 * written or pushed, and a signature that fails while an attempt writes its commit ends the save with the outcome of
 * the source, nothing pushed. In both cases the fetch of that attempt has already run and may have moved references
 * of the clone, which are emitted like those of every other fetch.
 * <p>
 * An optional {@link SaveStep} runs on every attempt, after the conflict check and before the commit is written, with
 * a read-only view of the base and of the tree the draft's edits produce on it. The edits it returns are added to the
 * draft's edits of the same commit, an edit on a path the draft also changed replacing the draft's edit. The edits
 * together are checked once more for a file and a directory overlap, against the base and between two puts, every path
 * of the edits counting as changed, so a step put that would replace a directory of the base, or turn a file into a
 * directory, is a conflict as well, while a step edit disjoint from the base's files, such as a counter, stays valid;
 * its refusal
 * ends the save with the outcome the refusal carries, {@link StoreOutcome#REFUSED} by default, and a fixed detail
 * naming the target only, and an {@link UncheckedIOException} it throws, or the view throws
 * for a blob of the attempt it cannot read, with the passed-on {@link GitOutcome#FAILED} naming the class of the
 * exception by {@link Class#getName()} only, without a further attempt. Every other exception of the step is not
 * caught and propagates unchanged to the caller of the save. In all three cases nothing is written or pushed, and the
 * draft and the remote target branch stay as they are; the fetch of the attempt may have moved the local mirror of the
 * target. A draft without
 * changes calls no step. The step's edits are written into the one signed, trailer-carrying save commit; there is no
 * second commit path. The step runs under the locks of the save: one that calls back into the writer gets
 * {@link StoreOutcome#REFUSED} for a draft expiry ({@link RepositoryGuard#exclusive}) instead of a deadlock.
 * <p>
 * Every put of the draft keeps the mode the draft holds the path in: an executable file stays executable and a
 * symbolic link stays one ({@link GitTreeEdit.Mode}); the step's view reports that mode ({@link SaveStep.Attempt#mode}).
 * A gitlink among the added or modified paths of the draft (mode {@code 160000}, a submodule entry a foreign tool
 * wrote) ends the save, after the conflict check and before any blob of the draft is read, as
 * {@link StoreOutcome#MALFORMED} with the detail {@value #GITLINK}, nothing written or pushed and the draft kept:
 * {@link GitTreeEdit.Mode} carries no gitlink, as for the finalize ({@link DocumentFinalization#GITLINK}).
 * <p>
 * The save is a cooperative compare-and-swap against the remote: a lease refusal, which {@code git-core} also reports
 * for a push that lost a race on the remote reference after the advertisement, starts the next attempt from the fetch,
 * up to the configured attempts, then the save is {@link GitOutcome#REJECTED}. Between two attempts the save pauses
 * through its {@link LeasePause}, after the transport lock was released and never after the last attempt, with the
 * bounded backoff of {@link LeasePause#backoff()} by default; a pause that is interrupted sets the interrupt flag again
 * and ends the save as {@link GitOutcome#REJECTED} with the detail {@code <target>}{@value #RETRY_INTERRUPTED}. After
 * the pause the save reads the closed flag of the clone ({@link Clone#isClosed()}): a writer closed while the pause
 * slept ends the save the same way, as {@link GitOutcome#REJECTED} with the detail {@code <target>}{@value #RETRY_CLOSED},
 * before the next attempt touches the released repository. A
 * permanent rejection of the push, for
 * example by a protected branch or a hook, ends the save at once as {@link GitOutcome#REJECTED}, and an unreachable
 * remote or invalid credentials end the save at once with nothing changed. Only after the remote accepted the commit
 * the local target branch moves by a {@link RefUpdate} expecting the base, with the reflog disabled (an I/O failure
 * there is logged and the save stays {@link SaveResult.Saved}), and the draft is deleted by
 * {@link ReferenceUpdater#compareAndDelete} expecting the applied draft commit, so a newer draft is kept; for a kept
 * draft the applied-draft reference records the applied commit, otherwise it is deleted with the draft. A draft
 * without changes is saved as the tip of an existing target branch, with no commit and no push; without the target
 * branch it is {@link GitOutcome#NOT_FOUND} and kept. The same holds for an attempt whose edits, the draft's and the
 * step's together, leave the tree of an existing target branch as it is, because another writer made the same change
 * or the step restores it (GDR-STORE-3): nothing is signed or pushed, the draft is settled and the save is
 * {@link SaveResult.Saved} with the tip that attempt fetched. The save commit is the only commit pushed; no other
 * commit the store writes is combined with it.
 * <p>
 * After the save released every lock, the references its fetches moved in the clone and the commit its push placed
 * on the target branch are emitted to the {@link StoreEvents} of the writer, so the index refreshes (GDR-STORE-9); a
 * save that moved nothing emits nothing. The caller's {@link SaveReceipt} records the key of the save before anything
 * is read and the commit of a {@link SaveResult.Saved} before that emission, so an exception of an observer, which
 * replaces the result, leaves the caller the commit (GDR-STORE-10).
 * <p>
 * The save copies the draft's files into the save commit by their blob ids ({@link GitTreeEdit.PutBlob}), reading no
 * blob of the draft, so a binary of any size is saved without being held in memory (GDR-STORE-27). A step's binaries,
 * uploads of the writer ({@link SaveStep.Edits#binaries()}), become puts by blob id the same way; a
 * {@link GitTreeEdit.PutBlob} among a step's edits, a handle of another writer and a consumed one end the save as
 * {@link StoreOutcome#MALFORMED} ({@link Uploads}), and the upload references of the binaries are deleted once the
 * push was accepted. Every blob the save does read, one the step reads through its view and one of the fetched
 * history, is read bounded by {@link #BLOB_LIMIT}; a larger one ends the attempt like an unreadable object, as the
 * passed-on {@link GitOutcome#FAILED} naming the class of the exception only. So does a commit of the draft or of the
 * fetched history that JGit 7.8.1 cannot parse, and a tree of the draft or of the fetched base that ends inside an
 * entry where the save reads it: every commit parse and commit walk of an attempt, and every read of those trees by the
 * save itself, goes through {@link RepositoryReader}, which turns JGit's unchecked parse failure into a
 * {@link CorruptObjectException} keeping it as the cause. The save commit is written by {@link InCoreWriter#write},
 * whose {@code DirCache.read} of JGit 7.8.1 reads every subtree of the fetched base; it runs that read through
 * {@link RepositoryReader} as well, so a truncated subtree of the base outside the paths the save reads ends the save
 * as the passed-on {@link GitOutcome#FAILED} with the same {@link CorruptObjectException}.
 * <p>
 * The tree reads of an attempt, the changed paths, the conflict and overlap checks, the draft's edits, the check
 * whether the edits leave the target's tree as it is and the step's read-only view, are in the package-private
 * {@link SaveTrees}; this class runs the save: requests, locks, attempts, signing, push and settling of the draft.
 * <p>
 * A detail names a reference or a field, never a path, a content, a pseudonym or an address (GDR-NFR-3).
 */
final class ExplicitSave {

    private static final CuiLogger LOGGER = new CuiLogger(ExplicitSave.class);

    /** The detail of a save whose draft does not exist. */
    private static final String DRAFT_NOT_FOUND = "draft: not found";

    /** The detail of an expected blob id that is no full object id. */
    private static final String INVALID_EXPECTED_BLOB_ID = "expectedBlobIds: not a full object id";

    /** The detail of a draft without changes in a repository without its target branch. */
    private static final String NOTHING_TO_SAVE = "draft: no changes and no target branch";

    /** The detail of a save whose message carries the subject of a finalize of its document. */
    static final String FINALIZE_SUBJECT = "message: finalize subject";

    /** The detail of a save of a draft that holds a gitlink; it names the class of the path, never the path. */
    static final String GITLINK = "draft: a gitlink path cannot be saved";

    /** The detail of a save whose per-attempt step refused, after the target. */
    private static final String STEP_REFUSED = ": step: refused";

    /** The detail of a save whose per-attempt step threw, after the target and before the class of the exception. */
    private static final String STEP_FAILED = ": step: ";

    /**
     * The detail of a save or finalize whose pause after a lost lease was interrupted, after the reference whose lease
     * was refused.
     */
    static final String RETRY_INTERRUPTED = ": lease refused, retry interrupted";

    /**
     * The detail of a save or finalize whose writer was closed during the pause after a lost lease, after the reference
     * whose lease was refused; the next attempt does not run.
     */
    static final String RETRY_CLOSED = ": lease refused, writer closed during the retry pause";

    /**
     * The largest blob the store reads into memory, 16 MiB: every read of a blob that a fetched branch, Git tag or note
     * controls, and of a draft blob, is bounded by it, so a remote cannot make the store allocate more for one object.
     */
    static final int BLOB_LIMIT = 16 * 1024 * 1024;

    /**
     * A blob larger than {@link #BLOB_LIMIT}: an {@link IOException}, so every read site maps it as it maps an
     * unreadable object, to a defined outcome naming the class of the exception only.
     */
    static final class BlobTooLargeException extends IOException {

        private static final long serialVersionUID = 1L;

        BlobTooLargeException() {
            super("blob exceeds " + BLOB_LIMIT + " bytes");
        }
    }

    /**
     * Reads a blob of at most {@link #BLOB_LIMIT} bytes. The size is asked first with
     * {@link ObjectReader#getObjectSize}, which reads the object header only (JGit 7.8.1), and a larger blob is refused
     * before {@link ObjectReader#open} could load its content: opening a loose object below the stream threshold of
     * JGit inflates it whole. The content is then read by {@link RepositoryReader#readBlob} of {@code git-core}, the one
     * reader of a blob, bounded by the same limit as the second check; a {@link LargeObjectException} JGit 7.8.1 still
     * raises there, for a blob it cannot hold in memory, is the {@link CorruptObjectException} that reader converts it
     * into, with the JGit exception as its cause.
     *
     * @param reader the reader of the repository
     * @param blob   the id of the blob
     * @return the content of the blob
     * @throws BlobTooLargeException  if the blob is larger than {@link #BLOB_LIMIT}
     * @throws CorruptObjectException if JGit cannot hold the blob in memory
     * @throws IOException            if the blob cannot be read
     */
    static byte[] readBlob(ObjectReader reader, AnyObjectId blob) throws IOException {
        if (reader.getObjectSize(blob, Constants.OBJ_BLOB) > BLOB_LIMIT) {
            throw new BlobTooLargeException();
        }
        return RepositoryReader.readBlob(reader, blob, BLOB_LIMIT).orElseThrow(BlobTooLargeException::new);
    }

    /**
     * Reads a blob of at most {@link #BLOB_LIMIT} bytes of a repository; see {@link #readBlob(ObjectReader, AnyObjectId)}.
     *
     * @param repository the repository
     * @param blob       the id of the blob
     * @return the content of the blob
     * @throws BlobTooLargeException if the blob is larger than {@link #BLOB_LIMIT}
     * @throws IOException           if the blob cannot be read
     */
    static byte[] readBlob(Repository repository, AnyObjectId blob) throws IOException {
        try (ObjectReader reader = repository.newObjectReader()) {
            return readBlob(reader, blob);
        }
    }

    private final Clone clone;
    private final RepositoryOperations operations;
    private final TechnicalUser user;
    private final Committing committing;
    private final int attempts;
    private final LeasePause pause;
    private final StoreEvents events;
    private final BranchHold hold;
    private final Uploads uploads;
    private final InCoreWriter writer = new InCoreWriter();
    private final ReferenceUpdater updater = new ReferenceUpdater(writer);

    /**
     * The bare clone a save writes to.
     *
     * @param alias      the alias of the repository
     * @param repository the opened bare clone
     * @param gitDir     the git directory of the bare clone, for the transport operations
     * @param guard      the in-process coordination of the clone
     * @param closed     the closed flag of the clone, set by {@link StoreClone#close()} before it releases the
     *                   repository; a save or finalize reads it after each pause between two attempts
     */
    record Clone(String alias, Repository repository, Path gitDir, RepositoryGuard guard, AtomicBoolean closed) {

        /**
         * Checks the components.
         *
         * @param alias      the alias
         * @param repository the opened clone
         * @param gitDir     the git directory
         * @param guard      the guard
         * @param closed     the closed flag
         * @throws NullPointerException if a component is {@code null}
         */
        Clone {
            Objects.requireNonNull(alias, "alias");
            Objects.requireNonNull(repository, "repository");
            Objects.requireNonNull(gitDir, "gitDir");
            Objects.requireNonNull(guard, "guard");
            Objects.requireNonNull(closed, "closed");
        }

        /**
         * Whether the clone was closed, its repository released or about to be.
         *
         * @return {@code true} once {@link StoreClone#close()} set the flag
         */
        boolean isClosed() {
            return closed.get();
        }
    }

    /**
     * What a save or version commit of a clone is made with: its identities, its signing seam and its clock.
     *
     * @param identities the commit identities
     * @param signatures the signing seam of the clone
     * @param clock      the clock of the commit times
     */
    record Committing(CommitIdentities identities, CommitSignatures signatures, Clock clock) {

        /**
         * Checks the components.
         *
         * @param identities the identities
         * @param signatures the signing seam
         * @param clock      the clock
         * @throws NullPointerException if a component is {@code null}
         */
        Committing {
            Objects.requireNonNull(identities, "identities");
            Objects.requireNonNull(signatures, "signatures");
            Objects.requireNonNull(clock, "clock");
        }
    }

    /**
     * Creates the explicit save of a clone.
     *
     * @param clone      the bare clone
     * @param operations the repository operations of {@code git-core}, for fetch and push
     * @param user       the technical user, holder of the credentials of every fetch and push
     * @param committing the identities, the signing seam and the clock of the save commits
     * @param attempts   the attempts of a save ({@code save.max-attempts}), at least 1
     * @param pause      the pause between two attempts after a lost lease
     * @param events     the notification seam of the writer, told of the moved references after the locks were
     *                   released
     * @param hold       the hold of the branches of the clone, through which every attempt fetches (GDR-STORE-26)
     * @param uploads    the uploads of the clone, which resolve the binaries of a step
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if {@code attempts} is less than 1
     */
    // the seams of one save, each a part of the clone the opening builds once
    @SuppressWarnings("java:S107")
    ExplicitSave(Clone clone, RepositoryOperations operations, TechnicalUser user, Committing committing,
            int attempts, LeasePause pause, StoreEvents events, BranchHold hold, Uploads uploads) {
        this.hold = Objects.requireNonNull(hold, "hold");
        this.uploads = Objects.requireNonNull(uploads, "uploads");
        this.clone = Objects.requireNonNull(clone, "clone");
        this.operations = Objects.requireNonNull(operations, "operations");
        this.user = Objects.requireNonNull(user, "user");
        this.committing = Objects.requireNonNull(committing, "committing");
        if (attempts < 1) {
            throw new IllegalArgumentException("attempts must be at least 1, was " + attempts);
        }
        this.attempts = attempts;
        this.pause = Objects.requireNonNull(pause, "pause");
        this.events = Objects.requireNonNull(events, "events");
    }

    /**
     * Saves the draft of the author for the document onto its target branch.
     *
     * @param author          the author, whose pseudonym names the draft reference
     * @param identity        the checked trailers of the caller's attestation, written after {@code Actor}, and
     *                        whether it was marked as verified
     * @param key             the document or entry
     * @param expectedBlobIds the blob id the caller loaded per path; the zero id expects the path to be absent
     * @param message         the commit message, before the trailers; a blank one is replaced by
     *                        {@link #defaultSubject}
     * @param step            the per-attempt step; {@code null} for none
     * @param receipt         the receipt of the call: the key is recorded before anything is read from the clone,
     *                        after the caller resolved the pseudonym and checked the trailers, the commit of a
     *                        {@link SaveResult.Saved} before the events of the save are emitted, so it holds the commit
     *                        also when an observer of that emission throws
     * @return {@link SaveResult.Saved} with the commit the target branch points at; {@link SaveResult.Conflicting}
     *         with every path whose blob on the fetched tip differs from its expected id; {@link SaveResult.NotSaved}
     *         with {@link StoreOutcome#MALFORMED} for an invalid pseudonym, an expected blob id that is no full object
     *         id (detail {@code expectedBlobIds: not a full object id}, never the value), a finalize subject as the
     *         message (of the document, and onto {@code main} of any document), a message with a line that starts with
     *         {@code ---} (detail {@value IdentityTrailers#MESSAGE_DIVIDER}, never the message), or a draft that holds
     *         a gitlink among its changed paths (detail {@value #GITLINK}),
     *         the outcome a refusal of the step carries ({@link StoreOutcome#REFUSED} by default, detail
     *         {@code <target>}{@value #STEP_REFUSED}), {@link StoreOutcome#REFUSED} for a refusal of the signing key
     *         source, for a target branch held before a commit outside the paths of its key (detail
     *         {@code <target>}{@value BranchHold#HELD_BEFORE}{@code <commit id>}) and for a save commit outside the
     *         paths of the store's own key (detail {@code <target>}{@value BranchHold#OUTSIDE_OWN_PATHS}),
     *         {@link StoreOutcome#UNAVAILABLE} for a signing key source that
     *         cannot be reached, {@link GitOutcome#NOT_FOUND} for a missing draft, the passed-on
     *         {@link GitOutcome#FAILED} for a step that threw an {@link java.io.UncheckedIOException} (every other
     *         exception of the step propagates), {@link GitOutcome#REJECTED} after every attempt lost its lease, when the pause after a lost
     *         lease was interrupted (detail {@code <target>}{@value #RETRY_INTERRUPTED}), when the writer was closed
     *         during that pause (detail {@code <target>}{@value #RETRY_CLOSED}) or at once for a permanent
     *         rejection of the push, or the passed-on outcome that ended the save, for example
     *         {@link GitOutcome#UNREACHABLE} or {@link GitOutcome#CREDENTIALS_INVALID}
     * @throws NullPointerException if an argument but {@code step}, a path or an expected blob id is {@code null}
     */
    SaveResult save(Author author, IdentityTrailers.Checked identity, DocumentKey key,
            Map<String, String> expectedBlobIds, String message, @Nullable SaveStep step, SaveReceipt receipt) {
        Objects.requireNonNull(author, "author");
        Objects.requireNonNull(identity, "identity");
        Objects.requireNonNull(key, "key");
        Map<String, String> expectations = Map.copyOf(Objects.requireNonNull(expectedBlobIds, "expectedBlobIds"));
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(receipt, "receipt");
        // recorded first, so a step that allocates another key for the write replaces it
        receipt.recordKey(key);
        String target = StoreReferences.target(key);
        Map<String, ObjectId> expected = new HashMap<>();
        for (Map.Entry<String, String> expectation : expectations.entrySet()) {
            if (!ObjectId.isId(expectation.getValue())) {
                return report(target, new SaveResult.NotSaved(StoreOutcome.MALFORMED, INVALID_EXPECTED_BLOB_ID));
            }
            expected.put(expectation.getKey(), ObjectId.fromString(expectation.getValue()));
        }
        var draftRef = StoreReferences.draft(author.pseudonym(), key);
        if (!draftRef.isOk()) {
            return report(target, SaveResult.NotSaved.of(draftRef));
        }
        var checkedMessage = IdentityTrailers.checkMessage(message);
        if (!checkedMessage.isOk()) {
            return report(target, SaveResult.NotSaved.of(checkedMessage));
        }
        String subject = message.isBlank() ? defaultSubject(key) : message;
        if (isReservedSubject(target, key, subject)) {
            return report(target, new SaveResult.NotSaved(StoreOutcome.MALFORMED, FINALIZE_SUBJECT));
        }
        var composed = IdentityTrailers.append(subject, author.pseudonym(), identity.trailers(), identity.verified());
        if (!composed.isOk()) {
            return report(target, SaveResult.NotSaved.of(composed));
        }
        var claims = uploads.claims();
        var request = new Request(author, target, Objects.requireNonNull(draftRef.value()), expected,
                Objects.requireNonNull(composed.value()), step, new ArrayList<>(), claims);
        RepositoryGuard guard = clone.guard();
        // the moves the fetch of an attempt made reach the observers also when the step or the signing key source
        // throws; the claims close first, so an observer finds the handles of the save released
        try (var emission = events.emission(request.updates()); claims) {
            SaveResult result = report(target, guard.shared(() -> guard.draft(request.draft(),
                    () -> saveDraft(request))));
            // recorded before the emission closes, so the caller holds the commit when an observer throws there
            if (result instanceof SaveResult.Saved(String commit)) {
                receipt.recordCommit(commit);
            }
            return result;
        }
    }

    /**
     * Reads the draft once and runs the attempts on that draft commit, all under the shared
     * side of the maintenance lock, so no expiry deletes or collects the draft between two attempts, and under the lock
     * of the draft, so the draft and its applied-draft reference are read after every earlier save of the draft has
     * settled.
     */
    private SaveResult saveDraft(Request request) {
        Repository repository = clone.repository();
        Ref draftTip;
        Ref appliedTip;
        try {
            draftTip = repository.exactRef(request.draft());
            appliedTip = repository.exactRef(StoreReferences.applied(request.draft()));
        } catch (IOException e) {
            return failed(request, e);
        }
        @Nullable ObjectId draft = draftTip == null ? null : draftTip.getObjectId();
        if (draft == null) {
            return notSaved(GitOutcome.NOT_FOUND, DRAFT_NOT_FOUND);
        }
        var drafted = new Drafted(draft, appliedTip == null ? null : appliedTip.getObjectId(),
                committing.signatures().lazy(request.target()));
        for (int attempt = 1; attempt <= attempts; attempt++) {
            Optional<SaveResult> done = clone.guard().transport(() -> attempt(request, drafted));
            if (done.isPresent()) {
                return done.get();
            }
            LOGGER.debug("A save in %s lost its lease, attempt %s of %s", clone.alias(), attempt, attempts);
            // the pause runs after the transport lock was released and never after the last attempt
            if (attempt < attempts) {
                if (!pause.pause(attempt)) {
                    return notSaved(GitOutcome.REJECTED, request.target() + RETRY_INTERRUPTED);
                }
                // a close during the pause released the repository: the next attempt would touch it
                if (clone.isClosed()) {
                    return notSaved(GitOutcome.REJECTED, request.target() + RETRY_CLOSED);
                }
            }
        }
        return notSaved(GitOutcome.REJECTED,
                request.target() + ": lease refused on every attempt (" + attempts + ")");
    }

    /**
     * Runs one attempt on the draft commit the save started with: fetches, pruning the mirrored references the remote
     * deleted, and applies the draft's changes onto the fetched base.
     *
     * @return the result of the save, or empty when the push lost its lease and the next attempt starts from the
     *         fetch
     */
    private Optional<SaveResult> attempt(Request request, Drafted drafted) {
        Repository repository = clone.repository();
        try {
            var fetched = hold.fetch(request.updates());
            if (!fetched.isOk()) {
                return Optional.of(SaveResult.NotSaved.of(fetched));
            }
            Optional<String> held = hold.held(request.target()).map(BranchHold::refusal);
            if (held.isPresent()) {
                return Optional.of(new SaveResult.NotSaved(StoreOutcome.REFUSED, held.get()));
            }
            Base base = base(repository, request.target());
            try (RevWalk walk = new RevWalk(repository)) {
                RevCommit draftCommit = RepositoryReader.parseCommit(walk, drafted.draft());
                @Nullable ObjectId baseId = base.commit();
                @Nullable RevCommit baseCommit = baseId == null ? null : RepositoryReader.parseCommit(walk, baseId);
                var changes = SaveTrees.changes(repository, draftCommit, baseCommit, drafted.applied());
                if (!changes.isOk()) {
                    return Optional.of(passedOn(changes));
                }
                List<PathChange> changed = Objects.requireNonNull(changes.value());
                if (changed.isEmpty()) {
                    return Optional.of(unchanged(request, drafted.draft(), base));
                }
                List<String> conflicts = SaveTrees.conflicts(repository, changed, request.expected(), baseCommit);
                if (!conflicts.isEmpty()) {
                    return Optional.of(new SaveResult.Conflicting(conflicts));
                }
                var edited = SaveTrees.edits(repository, changed, draftCommit.getTree());
                if (!edited.isOk()) {
                    return Optional.of(SaveResult.NotSaved.of(edited));
                }
                List<GitTreeEdit> edits = Objects.requireNonNull(edited.value());
                @Nullable SaveStep step = request.step();
                if (step == null) {
                    return apply(request, drafted, base, edits, List.of());
                }
                var stepped = step(request, step, new SaveTrees.View(repository, baseCommit, edits));
                SaveResult.@Nullable NotSaved ended = stepped.ended();
                if (ended != null) {
                    return Optional.of(ended);
                }
                List<GitTreeEdit> merged = merge(edits, Objects.requireNonNull(stepped.edits()));
                List<String> overlapping = SaveTrees.overlapping(repository, merged, baseCommit);
                if (!overlapping.isEmpty()) {
                    return Optional.of(new SaveResult.Conflicting(overlapping));
                }
                return apply(request, drafted, base, merged, stepped.consumed());
            }
        } catch (IOException e) {
            return Optional.of(failed(request, e));
        }
    }

    /**
     * Calls the per-attempt step. A refusal ends the save with the outcome it carries, {@link StoreOutcome#REFUSED} by
     * default, and the fixed detail {@code <target>}{@value #STEP_REFUSED}; an
     * {@link UncheckedIOException}, thrown by the store's own {@link SaveTrees.View} for a blob of the attempt it
     * cannot read or by the step for its own I/O failure, with the passed-on {@link GitOutcome#FAILED}, naming its class
     * by {@link Class#getName()} only and attaching no throwable to a log record. Every other exception of the step, a
     * {@link NullPointerException} for a step that returned no outcome included, propagates unchanged to the caller of
     * the save before anything was pushed; the locks of the save are released by their {@code finally} paths.
     */
    private Stepped step(Request request, SaveStep step, SaveTrees.View view) {
        SaveStep.Outcome outcome;
        try {
            outcome = Objects.requireNonNull(step.apply(view), "the step returned no outcome");
        } catch (UncheckedIOException e) {
            String type = e.getClass().getName();
            LOGGER.debug("The save step of a save in %s failed to read or write: %s", clone.alias(), type);
            return new Stepped(null, notSaved(GitOutcome.FAILED, request.target() + STEP_FAILED + type), List.of());
        }
        return switch (outcome) {
            case SaveStep.Edits(List<GitTreeEdit> edits, Map<String, BinaryRef> binaries) ->
                stepped(edits, binaries, request.claims());
            case SaveStep.Refusal(StoreOutcome refused) -> new Stepped(null,
                    new SaveResult.NotSaved(refused, request.target() + STEP_REFUSED), List.of());
        };
    }

    /**
     * The edits of a step with its binaries: a put by blob id among its edits is {@link StoreOutcome#MALFORMED}
     * ({@value Uploads#RAW_BLOB}), and so is a path both an edit and a binary name ({@value Uploads#PATH_TWICE}),
     * which {@link #merge} would otherwise reduce to the binary; every binary becomes a put by the id of its upload
     * after the issuer check ({@link Uploads#resolve}); nothing is written.
     */
    private Stepped stepped(List<GitTreeEdit> edits, Map<String, BinaryRef> binaries, Uploads.Claims claims) {
        if (Uploads.holdsRawBlob(edits)) {
            return new Stepped(null, new SaveResult.NotSaved(StoreOutcome.MALFORMED, Uploads.RAW_BLOB), List.of());
        }
        if (edits.stream().map(GitTreeEdit::path).anyMatch(binaries::containsKey)) {
            return new Stepped(null, new SaveResult.NotSaved(StoreOutcome.MALFORMED, Uploads.PATH_TWICE), List.of());
        }
        var resolved = uploads.resolve(binaries, claims);
        if (!resolved.isOk()) {
            return new Stepped(null, SaveResult.NotSaved.of(resolved), List.of());
        }
        Uploads.Resolved puts = Objects.requireNonNull(resolved.value());
        List<GitTreeEdit> all = new ArrayList<>(edits);
        all.addAll(puts.puts());
        return new Stepped(all, null, puts.consumed());
    }

    /**
     * The edits of the save commit: the draft's edits, each replaced by the step's edit of the same path, followed by
     * the step's edits of every other path. The step names each path once ({@link #stepped}).
     */
    private static List<GitTreeEdit> merge(List<GitTreeEdit> draftEdits, List<GitTreeEdit> stepEdits) {
        Map<String, GitTreeEdit> merged = new LinkedHashMap<>();
        draftEdits.forEach(edit -> merged.put(edit.path(), edit));
        stepEdits.forEach(edit -> merged.put(edit.path(), edit));
        return List.copyOf(merged.values());
    }

    /**
     * Whether a save message is reserved for a finalize: onto {@code main}, where every version commit lands, a first
     * paragraph with the form of a finalize subject of any document; onto another branch, a finalize subject of the
     * save's own document.
     */
    private static boolean isReservedSubject(String target, DocumentKey key, String message) {
        return StoreReferences.MAIN.equals(target) ? DocumentFinalization.isAnyFinalizeSubject(message)
                : DocumentFinalization.isFinalizeSubject(key, message);
    }

    /**
     * The subject of a save whose caller gave a blank message, {@code Save <collection>/<id>}, so the identity trailers
     * stay the last paragraph and never become the subject.
     */
    static String defaultSubject(DocumentKey key) {
        return "Save " + key.collection().name() + "/" + key.id();
    }

    /** The failure of an I/O error: the target and the class of the error, never its message. */
    private SaveResult failed(Request request, IOException e) {
        LOGGER.debug("I/O failure of a save in %s: %s", clone.alias(), e.getClass().getSimpleName());
        return notSaved(GitOutcome.FAILED, request.target() + ": " + e.getClass().getSimpleName());
    }

    /**
     * Writes the signed, trailer-carrying save commit, pushes it with the lease and, once accepted, moves the local
     * branch and settles the draft. A write that failed because the signing key source did not sign ends the save with
     * the outcome of the source. A local branch that cannot be moved after the remote accepted the commit does not undo
     * the save: it is logged by the class of the error only, and the next fetch mirrors the remote branch into the
     * clone. Once the push was accepted, the upload references of the step's binaries are deleted
     * ({@link Uploads#delete}); a save that writes no commit leaves them to the draft expiry.
     */
    private Optional<SaveResult> apply(Request request, Drafted drafted, Base base, List<GitTreeEdit> edits,
            List<Uploads.Consumed> consumed) throws IOException {
        if (leavesTargetAsItIs(clone.repository(), base, edits)) {
            return Optional.of(unchanged(request, drafted.draft(), base));
        }
        var prepared = drafted.signing().get();
        if (!prepared.isOk()) {
            return Optional.of(SaveResult.NotSaved.of(prepared));
        }
        CommitSignatures.Prepared signing = Objects.requireNonNull(prepared.value());
        var now = committing.clock().instant();
        CommitIdentities identities = committing.identities();
        var metadata = new GitCommitMetadata(identities.author(request.author(), now), identities.committer(now),
                request.message(), signing.signing());
        @Nullable ObjectId parent = base.commit();
        List<String> parents = parent == null ? List.of() : List.of(parent.name());
        GitResult<String> written = writer.write(clone.repository(), parents, metadata, edits);
        if (!written.isOk()) {
            Optional<StoreResult<Void>> unsigned = committing.signatures().outcomeOf(written, signing,
                    request.target());
            return Optional.of(unsigned.<SaveResult>map(SaveResult.NotSaved::of).orElseGet(() -> passedOn(written)));
        }
        ObjectId draft = drafted.draft();
        String commit = Objects.requireNonNull(written.value());
        // a commit the hold of every other instance would hold the target before is never published
        var checked = hold.beforePush(request.target(), ObjectId.fromString(commit));
        if (!checked.isOk()) {
            return Optional.of(SaveResult.NotSaved.of(checked));
        }
        Optional<String> refusal = Objects.requireNonNull(checked.value());
        if (refusal.isPresent()) {
            LOGGER.debug("A save in %s is refused: its commit or its history would be held", clone.alias());
            return Optional.of(new SaveResult.NotSaved(StoreOutcome.REFUSED, refusal.get()));
        }
        var pushed = operations.push(PushInput.builder().root(clone.gitDir()).remote(StoreReferences.ORIGIN)
                .localRef(commit).remoteRef(request.target()).expectedRemoteHead(base.lease().name())
                .credentials(user.credentials()).build());
        // git-core reports a leased push that lost a race on the remote reference as LEASE_REFUSED. That is an
        // advertisement that already shows another head, or a refusal worded as one of the lost-race messages of
        // JGitRepositoryOperations. A stale lock or a permanent failure worded "failed to update ref" is LEASE_REFUSED
        // too and retried until the attempts run out (git-core design GDR-CORE-7). Any other REJECTED ends the save at
        // once.
        if (pushed.outcome() == GitOutcome.LEASE_REFUSED) {
            return Optional.empty();
        }
        if (!pushed.isOk()) {
            return Optional.of(passedOn(pushed));
        }
        request.updates().add(StoreEvents.Update.pushed(request.target(), base.lease().name(), commit));
        try {
            hold.pushed(request.target(), ObjectId.fromString(commit));
        } catch (IOException e) {
            // the accepted push stays: the branch moves on below, the next fetch writes the fetched reference from
            // the remote, and an open before it records the branch's tip as fetched (BranchHold.open)
            LOGGER.debug("The fetched reference of a branch in %s was not moved: %s", clone.alias(),
                    e.getClass().getSimpleName());
        }
        try {
            moveLocal(request.target(), base.localExpected(), ObjectId.fromString(commit));
        } catch (IOException e) {
            String type = e.getClass().getSimpleName();
            LOGGER.debug("A local branch in %s was not moved after the accepted save: %s", clone.alias(), type);
            LOGGER.warn(GitStoreLogMessages.WARN.LOCAL_BRANCH_NOT_MOVED, clone.alias(), request.target(), type);
        }
        settle(request.draft(), draft);
        uploads.delete(consumed);
        return Optional.of(new SaveResult.Saved(commit));
    }

    /**
     * Whether the commit of the edits would hold the tree the target branch already holds: the branch exists and the
     * edits leave the tree of its tip as it is ({@link SaveTrees#leavesTreeAsItIs}). Without the target branch the save
     * commit creates it, so it is written whatever its tree.
     */
    private static boolean leavesTargetAsItIs(Repository repository, Base base, List<GitTreeEdit> edits)
            throws IOException {
        @Nullable ObjectId tip = base.commit();
        if (tip == null || ObjectId.zeroId().equals(base.lease())) {
            return false;
        }
        return SaveTrees.leavesTreeAsItIs(repository, tip, edits);
    }

    /**
     * A save that changes nothing: a draft without changes, or edits that leave the tree of the target branch as it is.
     * On an existing target branch it is saved as the branch tip itself, with no commit and no push, and the draft is
     * settled; without the target branch, which only a draft without changes reaches, nothing is saved and the draft
     * is kept, because no branch exists that a {@link SaveResult.Saved} could name.
     */
    private SaveResult unchanged(Request request, ObjectId draft, Base base) {
        @Nullable ObjectId tip = base.commit();
        if (tip == null || ObjectId.zeroId().equals(base.lease())) {
            return notSaved(GitOutcome.NOT_FOUND, NOTHING_TO_SAVE);
        }
        settle(request.draft(), draft);
        return new SaveResult.Saved(tip.name());
    }

    /**
     * The base of an attempt: the local tip of the target branch, else of {@code main} with the zero-id lease, else
     * nothing with the zero-id lease. The fetch before has pruned a target branch the remote deleted.
     */
    private static Base base(Repository repository, String target) throws IOException {
        Ref targetRef = repository.exactRef(target);
        @Nullable ObjectId tip = targetRef == null ? null : targetRef.getObjectId();
        if (tip != null) {
            return new Base(tip, tip, tip);
        }
        Ref main = repository.exactRef(StoreReferences.MAIN);
        @Nullable ObjectId start = main == null ? null : main.getObjectId();
        return new Base(start, ObjectId.zeroId(), ObjectId.zeroId());
    }

    /**
     * Moves the local target branch to the accepted commit, expecting the base. A failed move changes nothing the
     * remote holds; the next fetch mirrors the remote branch into the clone.
     */
    private void moveLocal(String target, ObjectId expected, ObjectId commit) throws IOException {
        RefUpdate update = clone.repository().updateRef(target);
        update.setExpectedOldObjectId(expected);
        update.setNewObjectId(commit);
        update.disableRefLog();
        RefUpdate.Result result = update.update();
        if (result != RefUpdate.Result.NEW && result != RefUpdate.Result.FAST_FORWARD) {
            LOGGER.debug("A local branch in %s was not moved after the accepted save: %s", clone.alias(), result);
        }
    }

    /**
     * Settles the draft after a save: deletes it by compare-and-delete, expecting the applied draft commit, together
     * with its applied-draft reference. A draft that moved meanwhile is kept, and its applied-draft reference is set to
     * the applied commit, so its next save applies only what it changed since.
     */
    private void settle(String draftRef, ObjectId applied) {
        String appliedRef = StoreReferences.applied(draftRef);
        var deleted = updater.compareAndDelete(clone.repository(), draftRef, applied.name(), attempts);
        if (deleted.isOk()) {
            setApplied(appliedRef, null);
        } else if (deleted.outcome() == GitOutcome.CONFLICT) {
            LOGGER.debug("The draft moved during the save and is kept");
            setApplied(appliedRef, applied);
        } else {
            LOGGER.debug("The draft was kept after the save: %s", deleted.outcome());
        }
    }

    /**
     * Points the applied-draft reference at the commit, or deletes it for {@code null}; without a reflog. Only a save
     * under the draft and transport locks and the expiry under the exclusive lock write it, so the update is forced. A
     * failure is logged by the class of the error only: the next save then applies the draft's changes since its merge
     * base.
     */
    private void setApplied(String appliedRef, @Nullable ObjectId commit) {
        Repository repository = clone.repository();
        try {
            if (commit == null && repository.exactRef(appliedRef) == null) {
                return;
            }
            RefUpdate update = repository.updateRef(appliedRef);
            update.setForceUpdate(true);
            update.disableRefLog();
            RefUpdate.Result result;
            if (commit == null) {
                result = update.delete();
            } else {
                update.setNewObjectId(commit);
                result = update.update();
            }
            LOGGER.debug("The applied-draft reference was written: %s", result);
        } catch (IOException e) {
            LOGGER.debug("The applied-draft reference was not written: %s", e.getClass().getSimpleName());
        }
    }

    /** Logs the result of a save and returns it. */
    private SaveResult report(String target, SaveResult result) {
        switch (result) {
            case SaveResult.Saved(String commit) -> LOGGER.info(GitStoreLogMessages.INFO.SAVED, clone.alias(), target,
                    commit);
            case SaveResult.Conflicting(List<String> paths) -> LOGGER.info(GitStoreLogMessages.INFO.SAVE_CONFLICT,
                    clone.alias(), target, paths.size());
            case SaveResult.NotSaved notSaved -> LOGGER.warn(GitStoreLogMessages.WARN.SAVE_NOT_COMPLETED,
                    clone.alias(), target, StoreResult.name(notSaved.outcome()));
        }
        return result;
    }

    private static SaveResult.NotSaved notSaved(GitOutcome outcome, String detail) {
        return new SaveResult.NotSaved(new StoreResult.PassedOn(outcome), detail);
    }

    private static SaveResult.NotSaved passedOn(GitResult<?> result) {
        GitOutcome outcome = result.outcome();
        @Nullable String detail = result.detail();
        String shown = detail == null ? outcome.name() : detail;
        return new SaveResult.NotSaved(new StoreResult.PassedOn(outcome), shown);
    }

    /**
     * The draft a save works on and its signing, both read once at its start.
     *
     * @param draft   the draft commit every attempt applies
     * @param applied the draft commit a former save applied while a newer draft was kept; {@code null} when none
     * @param signing the signing, prepared by the first attempt that writes a commit and re-used by the later ones
     */
    private record Drafted(ObjectId draft, @Nullable ObjectId applied, CommitSignatures.Lazy signing) {
    }

    /**
     * The input of a save.
     *
     * @param author   the author
     * @param target   the target branch
     * @param draft    the draft reference
     * @param expected the expected blob id per path
     * @param message  the commit message with its identity trailers
     * @param step     the per-attempt step; {@code null} for none
     * @param updates  the references the save moved, in the clone by its fetches and on the remote by its push,
     *                 collected on the saving thread and emitted after the locks were released
     * @param claims   the upload handles the step's binaries hold over all attempts
     */
    private record Request(Author author, String target, String draft, Map<String, ObjectId> expected,
    String message, @Nullable SaveStep step, List<StoreEvents.Update> updates, Uploads.Claims claims) {
    }

    /**
     * What the per-attempt step decided: the edits to add, or the result that ends the save.
     *
     * @param edits    the step's edits, its binaries as puts by blob id included; {@code null} when the save ended
     * @param ended    the result that ends the save; {@code null} when the step returned edits
     * @param consumed the uploads the step's binaries consume, deleted once the save is pushed
     */
    private record Stepped(@Nullable List<GitTreeEdit> edits, SaveResult.@Nullable NotSaved ended,
    List<Uploads.Consumed> consumed) {
    }

    /**
     * The base of an attempt.
     *
     * @param commit        the parent of the save commit; {@code null} for a root commit
     * @param lease         the id the remote target branch is expected at, the zero id for an absent branch
     * @param localExpected the id the local target branch is expected at when it moves, the zero id for an absent one
     */
    private record Base(@Nullable ObjectId commit, ObjectId lease, ObjectId localExpected) {
    }
}
