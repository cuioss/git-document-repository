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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;


import de.cuioss.git.document.core.GitIdentity;
import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.InCoreWriter;
import de.cuioss.git.document.core.ReferenceUpdater;
import de.cuioss.git.document.core.RepositoryReader;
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
import org.jspecify.annotations.Nullable;

/**
 * The explicit save of one bare clone (GDR-STORE-3, GDR-STORE-4, GDR-STORE-5, GDR-STORE-8): the draft's changes
 * applied onto the remote tip of the target branch as one commit, pushed with lease.
 * <p>
 * A save runs under the shared side of the clone's maintenance lock and under the lock of its draft reference, and
 * each of its attempts under the clone's transport lock ({@link RepositoryGuard}). The draft lock serialises the saves
 * of one draft within the process: a save reads the draft tip and its applied-draft reference only after every
 * earlier save of that draft has settled, so it never applies again the changes an earlier save applied. That holds
 * also when the earlier save could not write the applied-draft reference of a kept draft, when the acknowledgment of
 * its push was lost and when the process ended in between: every save records the draft commit it applies under the id
 * of its commit before it pushes ({@link StoreReferences#APPLYING}), and the next save, once its fetch shows that commit
 * on the target branch, writes the applied-draft reference before it reads a change. A reference that cannot be written
 * ends that save as the passed-on {@link GitOutcome#FAILED} with the detail
 * {@code <target>}{@value SaveAttempt#NOT_RECORDED}, nothing applied or pushed and the draft kept. A target branch the
 * remote deleted or rewrote after the earlier save no longer shows its commit, so a record written before the push then
 * counts for nothing, while the applied-draft reference still does. The save
 * reads the draft tip once, and every attempt applies that draft commit, so a draft written during the save is not
 * applied with the expectations and the message of this save. An attempt fetches through the {@link BranchHold} of the
 * clone, with the reference specifications {@link StoreReferences#FETCH_REF_SPECS}, passed explicitly, and the
 * credentials of the technical user, pruning every reference below {@code refs/fetched/heads/}, {@code refs/tags/} and
 * {@code refs/notes/} the remote deleted, and below {@code refs/heads/}: JGit 8.0.0 {@code Transport.fetch} adds, for
 * each given specification, the first configured one with a destination whose source equals the given one's, here
 * one of the clone's {@code remote.origin.fetch} specifications, which write nothing a given one matched first, and
 * prunes the destinations of all of them. None of
 * them reaches a draft or an applied-draft reference, so neither is ever pruned. The hold then moves every branch of the clone to its checked tip (GDR-STORE-26); a
 * target branch held before a commit outside the paths of its key ends the save as {@link StoreOutcome#REFUSED} with
 * the detail {@code <target>}{@value BranchHold#HELD_BEFORE}{@code <commit id>}, nothing written or pushed, since its
 * local tip is no lease the remote would accept. It takes the local tip of the target branch as the base; a target
 * branch that does not exist (any more) starts at the local tip of {@code main}, and at nothing, so the commit is a
 * root commit, without {@code main} and for a per-key collection, whose branch starts empty (GDR-STORE-29); it is
 * pushed against the zero-id lease, which expects the remote branch to be absent. The changes of the draft are the paths changed since the draft commit a former save applied
 * ({@link StoreReferences#APPLIED}), when the draft descends from it; otherwise between the merge base of draft tip
 * and base ({@code RepositoryReader.mergeBases}) and the draft tip ({@link RepositoryReader#changes}); without a merge
 * base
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
 * {@code <target>}{@value BranchHold#OUTSIDE_OWN_PATHS}, one whose tree is above the bound of a tree the same way, with
 * and without a restricted key, with {@code <target>}{@value BranchHold#TREE_ABOVE_BOUND}, and a commit whose history
 * the allowed signers, changed since the last hold, would hold, with {@code <target>}{@value
 * BranchHold#HELD_BEFORE}{@code <offending commit id>}; each with nothing pushed, no reference moved and the draft
 * kept, and a configured allowed-signers file that cannot be read with the result of {@link AllowedSigners#from}. A
 * blank message is replaced by the subject {@code Save <collection>/<id>} ({@link #defaultSubject}), so the trailers
 * never become the subject; a message whose first paragraph is the subject of a finalize of the document ({@link
 * DocumentFinalization#isFinalizeSubject}) or has the form of a finalize subject of any document ({@link
 * DocumentFinalization#isAnyFinalizeSubject}), onto whichever branch, is {@link StoreOutcome#MALFORMED} with the detail
 * {@value #FINALIZE_SUBJECT}, so the recovery of a finalize never takes a save commit for a version commit and no save
 * commit that reaches the chain of {@code main} carries such a subject. A message that would hide or imitate the
 * trailers of the store, by a line that starts with {@code ---}, a control character, the scissors line of Git or a
 * line in the form of a reserved trailer, is {@link StoreOutcome#MALFORMED} with the detail of
 * {@link IdentityTrailers#checkMessage}, before anything is read or written. The signing is prepared at most once per save, by the first attempt that writes a commit, and re-used by
 * the later attempts, so the public key is fetched once and a save of an unchanged draft never asks the source; a
 * source that refuses or cannot be reached ends the save with {@link StoreOutcome#REFUSED} or {@link
 * StoreOutcome#UNAVAILABLE} before anything is written or pushed, and a signature that fails while an attempt writes
 * its commit ends the save with the outcome of the source, nothing pushed. In both cases the fetch of that attempt has
 * already run and may have moved references of the clone, which are emitted like those of every other fetch.
 * <p>
 * An optional {@link SaveStep} runs on every attempt, after the conflict check and before the commit is written, with
 * a read-only view of the base and of the tree the draft's edits produce on it. The edits it returns are added to the
 * draft's edits of the same commit, an edit on a path the draft also changed replacing the draft's edit. An expected blob id of a path the step writes, moves or deletes is compared with the base
 * of the attempt as one of a path the draft changed is, and the difference is a conflict. The edits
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
 * changes calls no step, except one an earlier save applied as a whole and could not settle: its changes are on the
 * target branch, which must exist, and the step runs over its tip alone. The step's edits are written into the one signed, trailer-carrying save commit; there is no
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
 * example by a protected branch or a hook, ends the save at once as {@link GitOutcome#REJECTED}, and invalid
 * credentials end the save at once with nothing changed; an unreachable remote ends it as
 * {@link GitOutcome#UNREACHABLE}, where the push may still have reached the remote. Only after the remote accepted the
 * commit the local target branch moves by a {@link RefUpdate} expecting the base, with the reflog disabled (an I/O failure
 * there is logged and the save stays {@link SaveResult.Saved}), and the draft is deleted by
 * {@link ReferenceUpdater#compareAndDelete} expecting the applied draft commit, so a newer draft is kept; for a kept
 * draft the applied-draft reference records the applied commit, otherwise it is deleted with the draft, and the record
 * written before the push is deleted after either. A draft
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
 * content of a blob of the draft stored whole, so such a binary of any size is saved without being held in memory
 * (GDR-STORE-27). A blob stored as a pack delta is rebuilt in memory by JGit 8.0.0 {@code Pack.load} for the type
 * check of {@link RepositoryReader#findBlobSize}. A step's binaries,
 * uploads of the writer ({@link SaveStep.Edits#binaries()}), become puts by blob id the same way; a
 * {@link GitTreeEdit.PutBlob} among a step's edits, a handle of another writer and a consumed one end the save as
 * {@link StoreOutcome#MALFORMED} ({@link Uploads}), and the upload references of the binaries are deleted once the
 * push was accepted. A push that ends as the passed-on {@link GitOutcome#FAILED} or as
 * {@link GitOutcome#UNREACHABLE} may have been published unacknowledged: the handles of the step's binaries are
 * refused from then on, their references kept for the draft expiry. Every blob the save does read, one the step reads
 * through its view and one of the fetched history, is read bounded by {@link #BLOB_LIMIT}; a larger one ends the
 * attempt like an unreadable object, as the passed-on {@link GitOutcome#FAILED} naming the class of the exception
 * only. So does a commit of the draft or of the
 * fetched history that JGit 8.0.0 cannot parse, and a tree of the draft or of the fetched base that ends inside an
 * entry where the save reads it: every commit parse and commit walk of an attempt, and every read of those trees by the
 * save itself, goes through {@link RepositoryReader}, which turns JGit's unchecked parse failure into a
 * {@link CorruptObjectException} keeping it as the cause. The save commit is written by {@link InCoreWriter#write},
 * whose {@code DirCache.read} of JGit 8.0.0 reads every subtree of the fetched base; it runs that read through
 * {@link RepositoryReader} as well, so a truncated subtree of the base outside the paths the save reads ends the save
 * as the passed-on {@link GitOutcome#FAILED} with the same {@link CorruptObjectException}.
 * <p>
 * The tree reads of an attempt, the changed paths, the conflict and overlap checks, the draft's edits, the check
 * whether the edits leave the target's tree as it is and the step's read-only view, are in the package-private
 * {@link SaveTrees}. One attempt, its fetch, step, signing, push and settling of the draft, is the package-private
 * {@link SaveAttempt}; this class runs the save: requests, locks, the attempts with their pause, receipt and emission.
 * <p>
 * A detail names a reference or a field, never a path, a content or an address (GDR-NFR-3), and the only references it
 * names are branches: a draft reference, which carries the pseudonym of its author, is never one of them. The branch of
 * a per-key collection carries its readable key, which an application may choose to be a pseudonym (GDR-STORE-29), so a
 * detail that names such a branch, as that of a held one does, names it too.
 */
final class ExplicitSave {

    private static final CuiLogger LOGGER = new CuiLogger(ExplicitSave.class);

    /** The detail of a save whose draft does not exist. */
    private static final String DRAFT_NOT_FOUND = "draft: not found";

    /** The detail of an expected blob id that is no full object id. */
    static final String INVALID_EXPECTED_BLOB_ID = "expectedBlobIds: not a full object id";

    /** The detail of a save whose message carries the subject of a finalize of any document. */
    static final String FINALIZE_SUBJECT = SaveMessage.FINALIZE_SUBJECT;

    /**
     * The detail of a save or a finalize from a thread that holds a lock of the clone
     * ({@link RepositoryGuard#insideCallback()}): a save step or an anchor provider call that called the writer
     * inside the operation that called it. The nested operation would emit its events under the transport lock of the
     * outer one and wait there for the lock of an index or a subscription, whose holder may wait for the transport
     * lock, so it is refused before anything is read or written.
     */
    static final String IN_CALLBACK = "write: refused inside a callback that holds a lock of the clone";

    /** The detail of a save of a draft that holds a gitlink; it names the class of the path, never the path. */
    static final String GITLINK = "draft: a gitlink path cannot be saved";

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
     * {@link ObjectReader#getObjectSize}, which reads the object header only (JGit 8.0.0), and a larger blob is refused
     * before {@link ObjectReader#open} could load its content: opening a loose object below the stream threshold of
     * JGit inflates it whole. The content is then read by {@link RepositoryReader#readBlob} of {@code git-core}, the one
     * reader of a blob, bounded by the same limit as the second check; a {@link LargeObjectException} JGit 8.0.0 still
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
    private final SaveAttempt attempt;
    private final LeasePause pause;
    private final StoreEvents events;
    private final SaveBinaries binaries;

    /**
     * The bare clone a save writes to.
     *
     * @param alias      the alias of the repository
     * @param path       the path of the alias inside the repository, the empty text for the root
     * @param repository the opened bare clone
     * @param gitDir     the git directory of the bare clone, for the transport operations
     * @param guard      the in-process coordination of the clone
     * @param closed     the closed flag of the clone, set by {@link StoreClone#close()} before it releases the
     *                   repository; a save or finalize reads it after each pause between two attempts
     */
    record Clone(String alias, String path, Repository repository, Path gitDir, RepositoryGuard guard,
    AtomicBoolean closed) {

        /**
         * Checks the components.
         *
         * @param alias      the alias
         * @param path       the path
         * @param repository the opened clone
         * @param gitDir     the git directory
         * @param guard      the guard
         * @param closed     the closed flag
         * @throws NullPointerException if a component is {@code null}
         */
        Clone {
            Objects.requireNonNull(alias, "alias");
            Objects.requireNonNull(path, "path");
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
     * @param clone    the bare clone
     * @param attempt  the attempt of a save on the clone, with the repository operations, the technical user, the
     *                 identities, the signing seam, the clock, the attempts and the hold of the branches
     * @param pause    the pause between two attempts after a lost lease
     * @param events   the notification seam of the writer, told of the moved references after the locks were
     *                 released
     * @param binaries the binaries of the clone's saves, which resolve the binaries of a step
     * @throws NullPointerException if an argument is {@code null}
     */
    ExplicitSave(Clone clone, SaveAttempt attempt, LeasePause pause, StoreEvents events, SaveBinaries binaries) {
        this.clone = Objects.requireNonNull(clone, "clone");
        this.attempt = Objects.requireNonNull(attempt, "attempt");
        this.pause = Objects.requireNonNull(pause, "pause");
        this.events = Objects.requireNonNull(events, "events");
        this.binaries = Objects.requireNonNull(binaries, "binaries");
    }

    /**
     * Saves the draft of the author for the document onto its target branch.
     *
     * @param author          the author, whose pseudonym names the draft reference
     * @param message         the commit message, before the trailers, with the checked trailers of the caller's
     *                        attestation, written after {@code Actor}; a blank message is replaced by
     *                        {@link SaveMessage#defaultSubject}
     * @param key             the document or entry
     * @param expectedBlobIds the blob id the caller loaded per path; the zero id expects the path to be absent. It is
     *                        compared for every path the draft changed or the step writes, moves or deletes; one of
     *                        another path has no effect
     * @param step            the per-attempt step; {@code null} for none
     * @param receipt         the receipt of the call: the key is recorded before anything is read from the clone,
     *                        after the caller resolved the pseudonym and checked the trailers, the commit of a
     *                        {@link SaveResult.Saved} before the events of the save are emitted, so it holds the commit
     *                        also when an observer of that emission throws
     * @return {@link SaveResult.Saved} with the commit the target branch points at; {@link SaveResult.Conflicting}
     *         with every path whose blob on the fetched tip differs from its expected id; {@link SaveResult.NotSaved}
     *         with {@link StoreOutcome#MALFORMED} for an invalid pseudonym, an expected blob id that is no full object
     *         id (detail {@code expectedBlobIds: not a full object id}, never the value), an expected path that is no
     *         path of a repository (detail {@value Binaries#INVALID_EXPECTED_PATH}, never the path), a finalize
     *         subject as the message (of any document, onto whichever branch), a message
     *         {@link IdentityTrailers#checkMessage} refuses (its detail, never the message), or a draft that holds
     *         a gitlink among its changed paths (detail {@value #GITLINK}),
     *         the outcome a refusal of the step carries ({@link StoreOutcome#REFUSED} by default, detail
     *         {@code <target>}{@value SaveAttempt#STEP_REFUSED}), {@link StoreOutcome#REFUSED} for a refusal of the
     *         signing key source, for a target branch held before a commit outside the paths of its key (detail
     *         {@code <target>}{@value BranchHold#HELD_BEFORE}{@code <commit id>}) and for a save commit outside the
     *         paths of the store's own key (detail {@code <target>}{@value BranchHold#OUTSIDE_OWN_PATHS}) or with a
     *         tree above the bound (detail {@code <target>}{@value BranchHold#TREE_ABOVE_BOUND}), {@link
     *         StoreOutcome#UNAVAILABLE} for a signing key source that cannot be reached, {@link GitOutcome#NOT_FOUND}
     *         for a missing draft, the passed-on {@link GitOutcome#FAILED} for a step that threw an {@link
     *         java.io.UncheckedIOException} (every other exception of the step propagates), {@link GitOutcome#REJECTED}
     *         after every attempt lost its lease, when the pause after a lost lease was interrupted (detail {@code
     *         <target>}{@value #RETRY_INTERRUPTED}), when the writer was closed during that pause (detail {@code
     *         <target>}{@value #RETRY_CLOSED}) or at once for a permanent rejection of the push, or the passed-on
     *         outcome that ended the save, for example {@link GitOutcome#UNREACHABLE} or {@link
     *         GitOutcome#CREDENTIALS_INVALID}
     * @throws NullPointerException if an argument but {@code step}, a path or an expected blob id is {@code null}
     */
    SaveResult save(Author author, SaveMessage message, DocumentKey key, Map<String, String> expectedBlobIds,
            @Nullable SaveStep step, SaveReceipt receipt) {
        Objects.requireNonNull(author, "author");
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(key, "key");
        Map<String, String> expectations = Map.copyOf(Objects.requireNonNull(expectedBlobIds, "expectedBlobIds"));
        Objects.requireNonNull(receipt, "receipt");
        // recorded first, so a step that allocates another key for the write replaces it
        receipt.recordKey(key);
        String target = StoreReferences.target(key);
        if (clone.guard().insideCallback()) {
            return report(target, new SaveResult.NotSaved(StoreOutcome.REFUSED, IN_CALLBACK));
        }
        Map<String, ObjectId> expected = new HashMap<>();
        for (Map.Entry<String, String> expectation : expectations.entrySet()) {
            if (!RepositoryReader.isRepositoryPath(expectation.getKey())) {
                return report(target,
                        new SaveResult.NotSaved(StoreOutcome.MALFORMED, Binaries.INVALID_EXPECTED_PATH));
            }
            if (!GitIdentity.isFullCommitId(expectation.getValue())) {
                return report(target, new SaveResult.NotSaved(StoreOutcome.MALFORMED, INVALID_EXPECTED_BLOB_ID));
            }
            expected.put(expectation.getKey(), ObjectId.fromString(expectation.getValue()));
        }
        var draftRef = StoreReferences.draft(author.pseudonym(), key);
        if (!draftRef.isOk()) {
            return report(target, SaveResult.NotSaved.of(draftRef));
        }
        var composed = message.compose(author.pseudonym(), key);
        if (!composed.isOk()) {
            return report(target, SaveResult.NotSaved.of(composed));
        }
        String draft = Objects.requireNonNull(draftRef.value());
        var session = binaries.open();
        var request = new SaveRequest(author, target, key, draft, expected,
                Objects.requireNonNull(composed.value()), step, new ArrayList<>(), session);
        RepositoryGuard guard = clone.guard();
        // the moves the fetch of an attempt made reach the observers also when the step or the signing key source
        // throws; the session closes first, so an observer finds the handles of the save released
        try (var _ = events.emission(request.updates()); session) {
            SaveResult result = report(target, guard.shared(() -> guard.draft(draft,
                    () -> saveDraft(request, draft))));
            // recorded before the emission closes, so the caller holds the commit when an observer throws there
            if (result instanceof SaveResult.Saved(String commit)) {
                receipt.recordCommit(commit);
            }
            return result;
        }
    }

    /**
     * Saves what the per-attempt step returns onto the target branch of the document, from the step alone
     * (GDR-STORE-3): no draft is needed, read, recorded as applied or settled. A draft of the author for the document,
     * its applied-draft reference and the records below {@link StoreReferences#APPLYING} are the same after the call as
     * before it, whatever its end. The step runs on every attempt with the tip of the target branch as its view
     * ({@link SaveAttempt#runStep}), and everything else is as for {@link #save}: the lease and the attempts with
     * their pause, the hold, the signature, the trailers, the refusal of a finalize subject, the receipt, the events
     * and the binaries of the step. The save runs under the shared side of the maintenance lock and each attempt under
     * the transport lock; it takes the lock of no draft.
     *
     * @param author  the author of the commit
     * @param message the commit message, before the trailers, with the checked trailers of the caller's attestation
     * @param key     the document or entry
     * @param step    the per-attempt step
     * @param receipt the receipt of the call, filled as by {@link #save}
     * @return {@link SaveResult.Saved} with the save commit, or with the tip of the target branch when the step's
     *         edits leave its tree as it is; {@link SaveResult.Conflicting} for edits that overlap a file and a
     *         directory; {@link SaveResult.NotSaved} with the passed-on {@link GitOutcome#NOT_FOUND} and the detail
     *         {@value SaveAttempt#NO_TARGET_BRANCH} without the target branch, and with every other outcome of
     *         {@link #save} that does not concern a draft or an expected blob id
     * @throws NullPointerException if an argument is {@code null}
     */
    SaveResult saveFromStep(Author author, SaveMessage message, DocumentKey key, SaveStep step, SaveReceipt receipt) {
        Objects.requireNonNull(author, "author");
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(step, "step");
        Objects.requireNonNull(receipt, "receipt");
        receipt.recordKey(key);
        String target = StoreReferences.target(key);
        if (clone.guard().insideCallback()) {
            return report(target, new SaveResult.NotSaved(StoreOutcome.REFUSED, IN_CALLBACK));
        }
        var composed = message.compose(author.pseudonym(), key);
        if (!composed.isOk()) {
            return report(target, SaveResult.NotSaved.of(composed));
        }
        var session = binaries.open();
        var request = new SaveRequest(author, target, key, null, Map.of(),
                Objects.requireNonNull(composed.value()), step, new ArrayList<>(), session);
        RepositoryGuard guard = clone.guard();
        try (var _ = events.emission(request.updates()); session) {
            SaveResult result = report(target, guard.shared(() -> attempts(request,
                    attempt.undrafted(target), true)));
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
    private SaveResult saveDraft(SaveRequest request, String draftRef) {
        Repository repository = clone.repository();
        SaveAttempt.Drafted drafted;
        try {
            @Nullable Ref draftTip = RepositoryReader.reference(repository, draftRef).orElse(null);
            @Nullable ObjectId draft = draftTip == null ? null : draftTip.getObjectId();
            if (draft == null) {
                return SaveAttempt.notSaved(GitOutcome.NOT_FOUND, DRAFT_NOT_FOUND);
            }
            drafted = attempt.drafted(draft, request.target());
        } catch (IOException e) {
            return attempt.failed(request, e);
        }
        return attempts(request, drafted, false);
    }

    /**
     * Runs the attempts of a save with the pause after each lost lease.
     *
     * @param request  the save
     * @param drafted  the draft, or none, and the signing
     * @param stepOnly whether the save is from the step alone ({@link SaveAttempt#runStep})
     * @return the result of the save
     */
    private SaveResult attempts(SaveRequest request, SaveAttempt.Drafted drafted, boolean stepOnly) {
        int attempts = attempt.attempts();
        for (int number = 1; number <= attempts; number++) {
            Optional<SaveResult> done = clone.guard().transport(
                    () -> stepOnly ? attempt.runStep(request, drafted) : attempt.run(request, drafted));
            if (done.isPresent()) {
                return done.get();
            }
            LOGGER.debug("A save in %s lost its lease, attempt %s of %s", clone.alias(), number, attempts);
            // the pause runs after the transport lock was released and never after the last attempt
            if (number < attempts) {
                if (!pause.pause(number)) {
                    return SaveAttempt.notSaved(GitOutcome.REJECTED, request.target() + RETRY_INTERRUPTED);
                }
                // a close during the pause released the repository: the next attempt would touch it
                if (clone.isClosed()) {
                    return SaveAttempt.notSaved(GitOutcome.REJECTED, request.target() + RETRY_CLOSED);
                }
            }
        }
        return SaveAttempt.notSaved(GitOutcome.REJECTED,
                request.target() + ": lease refused on every attempt (" + attempts + ")");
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
}
