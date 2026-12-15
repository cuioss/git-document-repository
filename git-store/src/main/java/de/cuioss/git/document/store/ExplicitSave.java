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
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;


import de.cuioss.git.document.core.GitCommitMetadata;
import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.InCoreWriter;
import de.cuioss.git.document.core.ReferenceUpdater;
import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.core.RepositoryOperations.PushInput;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.core.RepositoryReader.ChangeType;
import de.cuioss.git.document.core.RepositoryReader.PathChange;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.LargeObjectException;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectChecker;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.revwalk.filter.RevFilter;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.PathFilter;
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
 * Every blob the save reads, of the draft and of the fetched base, is read bounded by {@link #BLOB_LIMIT}; a larger one
 * ends the attempt like an unreadable object, as the passed-on {@link GitOutcome#FAILED} naming the class of the
 * exception only. So does a commit of the draft or of the fetched history that JGit 7.8.1 cannot parse, and a tree of
 * the draft or of the fetched base that ends inside an entry where the save reads it: every commit parse and commit
 * walk of an attempt, and every read of those trees by the save itself, goes through {@link RepositoryReader}, which turns
 * JGit's unchecked parse failure into a {@link CorruptObjectException} keeping it as the cause. The save commit is
 * written by {@link InCoreWriter#write}, whose {@code DirCache.read} of JGit 7.8.1 reads every subtree of the fetched
 * base; it runs that read through {@link RepositoryReader} as well, so a truncated subtree of the base outside the
 * paths the save reads ends the save as the passed-on {@link GitOutcome#FAILED} with the same
 * {@link CorruptObjectException}.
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
    private final InCoreWriter writer = new InCoreWriter();
    private final ReferenceUpdater updater = new ReferenceUpdater(writer);
    private final RepositoryReader reader = new RepositoryReader();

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
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if {@code attempts} is less than 1
     */
    // the seams of one save, each a part of the clone the opening builds once
    @SuppressWarnings("java:S107")
    ExplicitSave(Clone clone, RepositoryOperations operations, TechnicalUser user, Committing committing,
            int attempts, LeasePause pause, StoreEvents events, BranchHold hold) {
        this.hold = Objects.requireNonNull(hold, "hold");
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
        var request = new Request(author, target, Objects.requireNonNull(draftRef.value()), expected,
                Objects.requireNonNull(composed.value()), step, new ArrayList<>());
        RepositoryGuard guard = clone.guard();
        // the moves the fetch of an attempt made reach the observers also when the step or the signing key source
        // throws
        try (var emission = events.emission(request.updates())) {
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
            Optional<StoreWriter.HeldBranch> held = hold.held(request.target());
            if (held.isPresent()) {
                return Optional.of(new SaveResult.NotSaved(StoreOutcome.REFUSED, BranchHold.refusal(held.get())));
            }
            Base base = base(repository, request.target());
            try (RevWalk walk = new RevWalk(repository)) {
                RevCommit draftCommit = RepositoryReader.parseCommit(walk, drafted.draft());
                @Nullable ObjectId baseId = base.commit();
                @Nullable RevCommit baseCommit = baseId == null ? null : RepositoryReader.parseCommit(walk, baseId);
                var changes = changes(repository, draftCommit, baseCommit, drafted.applied());
                if (!changes.isOk()) {
                    return Optional.of(passedOn(changes));
                }
                List<PathChange> changed = Objects.requireNonNull(changes.value());
                if (changed.isEmpty()) {
                    return Optional.of(unchanged(request, drafted.draft(), base));
                }
                List<String> conflicts = conflicts(repository, changed, request.expected(), baseCommit);
                if (!conflicts.isEmpty()) {
                    return Optional.of(new SaveResult.Conflicting(conflicts));
                }
                var edited = edits(repository, changed, draftCommit.getTree());
                if (!edited.isOk()) {
                    return Optional.of(SaveResult.NotSaved.of(edited));
                }
                List<GitTreeEdit> edits = Objects.requireNonNull(edited.value());
                @Nullable SaveStep step = request.step();
                if (step == null) {
                    return apply(request, drafted, base, edits);
                }
                var stepped = step(request, step, new AttemptView(repository, baseCommit, edits));
                SaveResult.@Nullable NotSaved ended = stepped.ended();
                if (ended != null) {
                    return Optional.of(ended);
                }
                List<GitTreeEdit> merged = merge(edits, Objects.requireNonNull(stepped.edits()));
                List<String> overlapping = overlapping(repository, merged, baseCommit);
                if (!overlapping.isEmpty()) {
                    return Optional.of(new SaveResult.Conflicting(overlapping));
                }
                return apply(request, drafted, base, merged);
            }
        } catch (IOException e) {
            return Optional.of(failed(request, e));
        }
    }

    /**
     * Calls the per-attempt step. A refusal ends the save with the outcome it carries, {@link StoreOutcome#REFUSED} by
     * default, and the fixed detail {@code <target>}{@value #STEP_REFUSED}; an
     * {@link UncheckedIOException}, thrown by the store's own {@link AttemptView} for a blob of the attempt it cannot
     * read or by the step for its own I/O failure, with the passed-on {@link GitOutcome#FAILED}, naming its class by
     * {@link Class#getName()} only and attaching no throwable to a log record. Every other exception of the step, a
     * {@link NullPointerException} for a step that returned no outcome included, propagates unchanged to the caller of
     * the save before anything was pushed; the locks of the save are released by their {@code finally} paths.
     */
    private Stepped step(Request request, SaveStep step, AttemptView view) {
        SaveStep.Outcome outcome;
        try {
            outcome = Objects.requireNonNull(step.apply(view), "the step returned no outcome");
        } catch (UncheckedIOException e) {
            String type = e.getClass().getName();
            LOGGER.debug("The save step of a save in %s failed to read or write: %s", clone.alias(), type);
            return new Stepped(null, notSaved(GitOutcome.FAILED, request.target() + STEP_FAILED + type));
        }
        return switch (outcome) {
            case SaveStep.Edits(List<GitTreeEdit> edits) -> new Stepped(edits, null);
            case SaveStep.Refusal(StoreOutcome refused) -> new Stepped(null,
                    new SaveResult.NotSaved(refused, request.target() + STEP_REFUSED));
        };
    }

    /**
     * The edits of the save commit: the draft's edits, each replaced by the step's edit of the same path, followed by
     * the step's edits of every other path.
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
     * clone.
     */
    private Optional<SaveResult> apply(Request request, Drafted drafted, Base base, List<GitTreeEdit> edits)
            throws IOException {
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
        return Optional.of(new SaveResult.Saved(commit));
    }

    /**
     * Whether the commit of the edits would hold the tree the target branch already holds: the branch exists, every put
     * sets a file of its tip to the content and mode the tip holds it in, and every delete names a path the tip holds
     * no file at, a directory included (JGit 7.8.1 {@code DirCacheEditor.DeletePath} removes a single file entry).
     * An edit whose path {@code InCoreWriter.write} refuses is never taken as unchanged, so the writer refuses it; the
     * rules between two paths apply only to a commit that is written. Without the target branch the save commit creates
     * it, so it is written whatever its tree. No blob is read: the id of the content of a put is computed by
     * {@link ObjectInserter.Formatter}, which writes no object (JGit 7.8.1).
     */
    private static boolean leavesTargetAsItIs(Repository repository, Base base, List<GitTreeEdit> edits)
            throws IOException {
        @Nullable ObjectId tip = base.commit();
        if (tip == null || ObjectId.zeroId().equals(base.lease())) {
            return false;
        }
        try (RevWalk walk = new RevWalk(repository); var formatter = new ObjectInserter.Formatter()) {
            ObjectReader objects = walk.getObjectReader();
            RevTree tree = RepositoryReader.parseCommit(walk, tip).getTree();
            for (GitTreeEdit edit : edits) {
                if (!isWritablePath(edit)) {
                    return false;
                }
                // the path lookups of the one reader: empty for a path the tree does not hold, and a tree that ends
                // inside an entry is the CorruptObjectException that ends the save as the passed-on FAILED
                Optional<FileMode> held = RepositoryReader.findMode(objects, edit.path(), tree);
                boolean same = switch (edit) {
                    case GitTreeEdit.Delete delete -> held.isEmpty() || isTree(held.get());
                    // a directory or a gitlink never holds the id of a blob, so only a file reaches the mode
                    case GitTreeEdit.Put put -> held.isPresent()
                            && RepositoryReader.findObjectId(objects, edit.path(), tree)
                            .filter(formatter.idFor(Constants.OBJ_BLOB, put.content())::equals).isPresent()
                            && DocumentFinalization.mode(held.get().getBits()) == put.mode();
                };
                if (!same) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Whether the path of an edit passes the check {@code InCoreWriter.write} applies to it: a put's path the checks for
     * every host, those of Windows and macOS included, a delete's path those JGit applies on every host.
     */
    private static boolean isWritablePath(GitTreeEdit edit) {
        ObjectChecker checker = switch (edit) {
            case GitTreeEdit.Put put -> new ObjectChecker().setSafeForWindows(true).setSafeForMacOS(true);
            case GitTreeEdit.Delete delete -> new ObjectChecker();
        };
        try {
            checker.checkPath(edit.path());
            return true;
        } catch (CorruptObjectException e) {
            return false;
        }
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
     * The paths the draft changed: since the draft commit a former save applied, when the draft descends from it;
     * otherwise between the merge base of draft tip and base and the draft tip, or every entry of the draft tree when
     * there is no merge base ({@link #entries}).
     */
    private GitResult<List<PathChange>> changes(Repository repository, RevCommit draft, @Nullable RevCommit base,
            @Nullable ObjectId applied) throws IOException {
        // RepositoryReader.changes returns a commit or tree JGit cannot parse as FAILED itself
        if (applied != null && descends(repository, draft, applied)) {
            return reader.changes(repository, applied.name(), draft.name());
        }
        @Nullable ObjectId mergeBase = base == null ? null : mergeBase(repository, draft, base);
        if (mergeBase != null) {
            return reader.changes(repository, mergeBase.name(), draft.name());
        }
        RevTree tree = draft.getTree();
        return GitResult.ok(RepositoryReader.read(tree, "tree", () -> entries(repository, tree)));
    }

    /**
     * Every entry of a tree but a directory, each as an added path: a regular or executable file, a symbolic link and
     * a gitlink alike, so {@link #edits} sees a gitlink and keeps the mode of a symbolic link. A recursive
     * {@link TreeWalk} of JGit 7.8.1 enters only subtrees (mode {@code 040000}); a gitlink (mode {@code 160000}) is
     * returned as an entry and never entered. No blob is read.
     */
    private static List<PathChange> entries(Repository repository, RevTree tree) throws IOException {
        List<PathChange> entries = new ArrayList<>();
        try (TreeWalk walk = new TreeWalk(repository)) {
            walk.addTree(tree);
            walk.setRecursive(true);
            while (walk.next()) {
                entries.add(new PathChange(walk.getPathString(), ChangeType.ADDED));
            }
        }
        return entries;
    }

    private static @Nullable ObjectId mergeBase(Repository repository, RevCommit draft, RevCommit base)
            throws IOException {
        try (RevWalk walk = new RevWalk(repository)) {
            walk.setRevFilter(RevFilter.MERGE_BASE);
            walk.markStart(RepositoryReader.parseCommit(walk, draft));
            walk.markStart(RepositoryReader.parseCommit(walk, base));
            return RepositoryReader.next(walk, base).map(RevCommit::copy).orElse(null);
        }
    }

    /** Whether the draft commit descends from, or is, the commit a former save applied. */
    private static boolean descends(Repository repository, RevCommit draft, ObjectId applied) throws IOException {
        try (RevWalk walk = new RevWalk(repository)) {
            return RepositoryReader.isMergedInto(walk, RepositoryReader.parseCommit(walk, applied),
                    RepositoryReader.parseCommit(walk, draft));
        }
    }

    /**
     * Every changed path with an expected blob id that differs from the path's blob on the base, and every written
     * path that overlaps the base as a file and a directory in a way the draft did not resolve.
     */
    private static List<String> conflicts(Repository repository, List<PathChange> changed,
            Map<String, ObjectId> expected, @Nullable RevCommit base) throws IOException {
        Set<String> changedPaths = new HashSet<>();
        changed.forEach(change -> changedPaths.add(change.path()));
        List<String> conflicts = new ArrayList<>();
        for (PathChange change : changed) {
            ObjectId expectation = expected.get(change.path());
            boolean differs = expectation != null && !expectation.equals(blob(repository, change.path(), base));
            boolean overlaps = change.type() != ChangeType.DELETED && base != null
                    && overlaps(repository, change.path(), changedPaths, base);
            if (differs || overlaps) {
                conflicts.add(change.path());
            }
        }
        return conflicts;
    }

    /**
     * Whether writing a file at the path would replace what the draft did not change on the base: a file of the base
     * at one of the path's parents, which the edit turns into a directory, or a file of the base below the path, which
     * the edit replaces by the file. A change of the draft at that place, such as the delete of the parent file,
     * resolves the overlap.
     */
    private static boolean overlaps(Repository repository, String path, Set<String> changed, RevCommit base)
            throws IOException {
        for (int slash = path.indexOf('/'); slash > 0; slash = path.indexOf('/', slash + 1)) {
            String parent = path.substring(0, slash);
            if (!changed.contains(parent) && isFile(repository, parent, base)) {
                return true;
            }
        }
        RevTree tree = base.getTree();
        return RepositoryReader.read(tree, "tree", () -> holdsUnchangedBelow(repository, path, changed, tree));
    }

    /** Whether the tree holds a path below the path that the draft did not change. */
    private static boolean holdsUnchangedBelow(Repository repository, String path, Set<String> changed, RevTree tree)
            throws IOException {
        try (TreeWalk below = new TreeWalk(repository)) {
            below.addTree(tree);
            below.setRecursive(true);
            below.setFilter(PathFilter.create(path));
            while (below.next()) {
                if (!changed.contains(below.getPathString())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Every put of the save commit's edits, the draft's and the step's together, that overlaps as a file and a
     * directory what the edits do not resolve: another put at one of its parents or below it, or the base as
     * {@link #overlaps} checks it with every path of the edits counting as changed. Sorted and distinct.
     */
    private static List<String> overlapping(Repository repository, List<GitTreeEdit> edits, @Nullable RevCommit base)
            throws IOException {
        Set<String> paths = new HashSet<>();
        Set<String> puts = new HashSet<>();
        for (GitTreeEdit edit : edits) {
            paths.add(edit.path());
            if (edit instanceof GitTreeEdit.Put) {
                puts.add(edit.path());
            }
        }
        Set<String> conflicts = new TreeSet<>();
        for (String path : puts) {
            if (nested(path, puts) || base != null && overlaps(repository, path, paths, base)) {
                conflicts.add(path);
            }
        }
        return List.copyOf(conflicts);
    }

    /** Whether another put lies at one of the path's parents or below the path. */
    private static boolean nested(String path, Set<String> puts) {
        for (int slash = path.indexOf('/'); slash > 0; slash = path.indexOf('/', slash + 1)) {
            if (puts.contains(path.substring(0, slash))) {
                return true;
            }
        }
        String prefix = path + "/";
        return puts.stream().anyMatch(other -> other.startsWith(prefix));
    }

    /** Whether the commit holds a file, anything but a directory, at the path. */
    private static boolean isFile(Repository repository, String path, RevCommit commit) throws IOException {
        try (ObjectReader objects = repository.newObjectReader()) {
            return RepositoryReader.findMode(objects, path, commit.getTree()).filter(mode -> !isTree(mode))
                    .isPresent();
        }
    }

    /** Whether a mode is that of a directory. */
    private static boolean isTree(FileMode mode) {
        return (mode.getBits() & FileMode.TYPE_MASK) == FileMode.TYPE_TREE;
    }

    /** The blob id of a path on a commit; the zero id when the commit or the path is absent. */
    private static ObjectId blob(Repository repository, String path, @Nullable RevCommit commit) throws IOException {
        if (commit == null) {
            return ObjectId.zeroId();
        }
        try (ObjectReader objects = repository.newObjectReader()) {
            return RepositoryReader.findObjectId(objects, path, commit.getTree()).orElse(ObjectId.zeroId());
        }
    }

    /**
     * The edits of the save: the content of every added or modified path of the draft with the mode the draft holds it
     * in, so an executable file or a symbolic link stays one ({@link DocumentFinalization#mode}), and a delete of every
     * other. A gitlink among the added or modified paths (mode {@code 160000}, a submodule entry a foreign tool wrote
     * into the draft) names a commit of another repository, not a blob, and {@link GitTreeEdit.Mode} carries no gitlink: it
     * ends the save as {@link StoreOutcome#MALFORMED} with the detail {@value #GITLINK}, which names the class of the
     * path, never the path, before any blob of the draft is read.
     *
     * @return {@link StoreOutcome#OK} with the edits, or {@link StoreOutcome#MALFORMED} with {@value #GITLINK}
     */
    private static StoreResult<List<GitTreeEdit>> edits(Repository repository, List<PathChange> changed,
            RevTree draftTree) throws IOException {
        for (PathChange change : changed) {
            if (change.type() != ChangeType.DELETED
                    && FileMode.GITLINK.equals(draftMode(repository, change, draftTree))) {
                return StoreResult.of(StoreOutcome.MALFORMED, GITLINK);
            }
        }
        List<GitTreeEdit> edits = new ArrayList<>(changed.size());
        for (PathChange change : changed) {
            if (change.type() == ChangeType.DELETED) {
                edits.add(new GitTreeEdit.Delete(change.path()));
            } else {
                ObjectId blob;
                try (ObjectReader objects = repository.newObjectReader()) {
                    blob = RepositoryReader.findObjectId(objects, change.path(), draftTree)
                            .orElseThrow(() -> new IllegalStateException(CHANGED_PATH_ON_DRAFT));
                }
                byte[] content = readBlob(repository, blob);
                edits.add(new GitTreeEdit.Put(change.path(), content,
                        DocumentFinalization.mode(draftMode(repository, change, draftTree))));
            }
        }
        return StoreResult.ok(edits);
    }

    /** The detail of a changed path the draft tree does not hold, which the diff of the draft never reports. */
    private static final String CHANGED_PATH_ON_DRAFT = "a changed path exists on the draft";

    /** The raw mode of an added or modified path in the draft tree, read from the tree entry without its object. */
    private static int draftMode(Repository repository, PathChange change, RevTree draftTree) throws IOException {
        try (ObjectReader objects = repository.newObjectReader()) {
            return RepositoryReader.findMode(objects, change.path(), draftTree).map(FileMode::getBits)
                    .orElseThrow(() -> new IllegalStateException(CHANGED_PATH_ON_DRAFT));
        }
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
     */
    private record Request(Author author, String target, String draft, Map<String, ObjectId> expected,
    String message, @Nullable SaveStep step, List<StoreEvents.Update> updates) {
    }

    /**
     * What the per-attempt step decided: the edits to add, or the result that ends the save.
     *
     * @param edits the step's edits; {@code null} when the save ended
     * @param ended the result that ends the save; {@code null} when the step returned edits
     */
    private record Stepped(@Nullable List<GitTreeEdit> edits, SaveResult.@Nullable NotSaved ended) {
    }

    /**
     * The read-only view of one attempt given to the per-attempt step: the base tree overlaid with the draft's edits,
     * read on demand, writing no object. The blob ids of a directory come from one walk of the base tree, overlaid
     * with the ids of the draft's puts, computed by {@link ObjectInserter.Formatter} without writing an object, and its
     * modes from one walk overlaid with the modes of those puts; no blob is read for them. A read failure surfaces as
     * an {@link UncheckedIOException}, which ends the save with the passed-on {@link GitOutcome#FAILED}. That includes
     * a tree of the base that ends inside an entry, for which the {@code CanonicalTreeParser} of JGit 7.8.1 raises
     * {@link ArrayIndexOutOfBoundsException}.
     */
    private static final class AttemptView implements SaveStep.Attempt {

        /** The name of the argument the directory reads take, as their null checks report it. */
        private static final String DIRECTORY = "directory";

        private final Repository repository;
        private final @Nullable RevCommit base;
        private final Map<String, GitTreeEdit> edits = new HashMap<>();

        AttemptView(Repository repository, @Nullable RevCommit base, List<GitTreeEdit> draftEdits) {
            this.repository = repository;
            this.base = base;
            draftEdits.forEach(edit -> edits.put(edit.path(), edit));
        }

        @Override
        public @Nullable String tip() {
            return base == null ? null : base.name();
        }

        @Override
        public Optional<byte[]> tipContent(String path) {
            Objects.requireNonNull(path, "path");
            try {
                return baseContent(path);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Override
        public Optional<byte[]> content(String path) {
            Objects.requireNonNull(path, "path");
            GitTreeEdit edit = edits.get(path);
            if (edit instanceof GitTreeEdit.Put put) {
                return Optional.of(put.content());
            }
            if (edit != null || replaced(path) || becameDirectory(path)) {
                return Optional.empty();
            }
            return tipContent(path);
        }

        @Override
        public Optional<GitTreeEdit.Mode> mode(String path) {
            Objects.requireNonNull(path, "path");
            GitTreeEdit edit = edits.get(path);
            if (edit instanceof GitTreeEdit.Put put) {
                return Optional.of(put.mode());
            }
            if (edit != null || replaced(path) || becameDirectory(path) || base == null || path.isEmpty()) {
                return Optional.empty();
            }
            try (ObjectReader objects = repository.newObjectReader()) {
                // a gitlink names a commit of another repository, no file of this tree: it has no file mode
                return RepositoryReader.findMode(objects, path, base.getTree())
                        .filter(found -> !FileMode.TREE.equals(found) && !FileMode.GITLINK.equals(found))
                        .map(found -> DocumentFinalization.mode(found.getBits()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Override
        public List<String> paths(String directory) {
            Objects.requireNonNull(directory, DIRECTORY);
            String prefix = directory.isEmpty() ? "" : directory + "/";
            Set<String> paths = new TreeSet<>();
            @Nullable RevCommit commit = base;
            if (commit != null) {
                try {
                    RepositoryReader.read(commit.getTree(), "tree", () -> {
                        try (TreeWalk walk = new TreeWalk(repository)) {
                            walk.addTree(commit.getTree());
                            walk.setRecursive(true);
                            if (!directory.isEmpty()) {
                                walk.setFilter(PathFilter.create(directory));
                            }
                            while (walk.next()) {
                                String path = walk.getPathString();
                                if (path.startsWith(prefix) && !edits.containsKey(path) && !replaced(path)
                                        && !becameDirectory(path)) {
                                    paths.add(path);
                                }
                            }
                        }
                        return paths;
                    });
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            edits.values().stream().filter(GitTreeEdit.Put.class::isInstance).map(GitTreeEdit::path)
                    .filter(path -> path.startsWith(prefix)).forEach(paths::add);
            return List.copyOf(paths);
        }

        @Override
        public Map<String, String> tipBlobIds(String directory) {
            Objects.requireNonNull(directory, DIRECTORY);
            return Collections.unmodifiableMap(baseFiles(directory, false, AttemptView::blobId));
        }

        @Override
        public Map<String, String> blobIds(String directory) {
            Objects.requireNonNull(directory, DIRECTORY);
            String prefix = directory.isEmpty() ? "" : directory + "/";
            Map<String, String> ids = baseFiles(directory, true, AttemptView::blobId);
            // JGit 7.8.1 ObjectInserter.Formatter computes the id a blob of the content would have, writing nothing
            try (var formatter = new ObjectInserter.Formatter()) {
                for (GitTreeEdit edit : edits.values()) {
                    if (edit instanceof GitTreeEdit.Put put && put.path().startsWith(prefix)) {
                        ids.put(put.path(), formatter.idFor(Constants.OBJ_BLOB, put.content()).name());
                    }
                }
            }
            return Collections.unmodifiableMap(ids);
        }

        @Override
        public Map<String, GitTreeEdit.Mode> tipModes(String directory) {
            Objects.requireNonNull(directory, DIRECTORY);
            return Collections.unmodifiableMap(baseFiles(directory, false, AttemptView::fileMode));
        }

        @Override
        public Map<String, GitTreeEdit.Mode> modes(String directory) {
            Objects.requireNonNull(directory, DIRECTORY);
            String prefix = directory.isEmpty() ? "" : directory + "/";
            Map<String, GitTreeEdit.Mode> modes = baseFiles(directory, true, AttemptView::fileMode);
            for (GitTreeEdit edit : edits.values()) {
                if (edit instanceof GitTreeEdit.Put put && put.path().startsWith(prefix)) {
                    modes.put(put.path(), put.mode());
                }
            }
            return Collections.unmodifiableMap(modes);
        }

        /** The mode of the file the walk stands on, which is no directory and no gitlink. */
        private static GitTreeEdit.Mode fileMode(TreeWalk walk) {
            return DocumentFinalization.mode(walk.getRawMode(0));
        }

        /** The blob id of the file the walk stands on. */
        private static String blobId(TreeWalk walk) {
            return walk.getObjectId(0).name();
        }

        /**
         * What one walk of the trees of the base reads of every file below a directory, by path in path order, without
         * a blob; a gitlink is not listed. With {@code overlaid}, a path the draft edits, or that a put of the draft
         * replaced or turned into a directory, is left out as well.
         */
        private <V> Map<String, V> baseFiles(String directory, boolean overlaid, Function<TreeWalk, V> read) {
            String prefix = directory.isEmpty() ? "" : directory + "/";
            Map<String, V> files = new TreeMap<>();
            @Nullable RevCommit commit = base;
            if (commit == null) {
                return files;
            }
            // a tree of the base that ends inside an entry is the CorruptObjectException of the one reader, with the
            // ArrayIndexOutOfBoundsException of JGit 7.8.1 CanonicalTreeParser as its cause
            try {
                RepositoryReader.read(commit.getTree(), "tree", () -> {
                    try (TreeWalk walk = new TreeWalk(repository)) {
                        walk.addTree(commit.getTree());
                        walk.setRecursive(true);
                        if (!directory.isEmpty()) {
                            // JGit 7.8.1 PathFilter.create matches the directory and every path below it
                            walk.setFilter(PathFilter.create(directory));
                        }
                        while (walk.next()) {
                            String path = walk.getPathString();
                            // JGit 7.8.1 FileMode.GITLINK: a submodule entry, a commit of another repository, no file
                            boolean file = !FileMode.GITLINK.equals(walk.getRawMode(0));
                            boolean kept = !overlaid
                                    || !edits.containsKey(path) && !replaced(path) && !becameDirectory(path);
                            if (file && kept && path.startsWith(prefix)) {
                                files.put(path, read.apply(walk));
                            }
                        }
                    }
                    return files;
                });
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return files;
        }

        /** Whether a put of the draft at one of the path's parents replaced the directory holding the path. */
        private boolean replaced(String path) {
            for (int slash = path.indexOf('/'); slash > 0; slash = path.indexOf('/', slash + 1)) {
                if (edits.get(path.substring(0, slash)) instanceof GitTreeEdit.Put) {
                    return true;
                }
            }
            return false;
        }

        /** Whether a put of the draft below the path turned a file of the base at the path into a directory. */
        private boolean becameDirectory(String path) {
            String prefix = path + "/";
            return edits.values().stream()
                    .anyMatch(edit -> edit instanceof GitTreeEdit.Put && edit.path().startsWith(prefix));
        }

        private Optional<byte[]> baseContent(String path) throws IOException {
            if (base == null || path.isEmpty()) {
                return Optional.empty();
            }
            Optional<ObjectId> blob;
            try (ObjectReader objects = repository.newObjectReader()) {
                boolean file = RepositoryReader.findMode(objects, path, base.getTree())
                        .filter(found -> !FileMode.TREE.equals(found)).isPresent();
                blob = file ? RepositoryReader.findObjectId(objects, path, base.getTree()) : Optional.empty();
            }
            if (blob.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(readBlob(repository, blob.get()));
        }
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
