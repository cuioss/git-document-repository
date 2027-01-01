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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Pattern;


import de.cuioss.git.document.core.GitCommitMetadata;
import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.InCoreMerger;
import de.cuioss.git.document.core.InCoreWriter;
import de.cuioss.git.document.core.MergeResult;
import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.core.RepositoryOperations.FetchInput;
import de.cuioss.git.document.core.RepositoryOperations.PushInput;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.EmptyTreeIterator;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.TreeFilter;
import org.jspecify.annotations.Nullable;

/**
 * The finalizing of a document or numbered entry of one bare clone into a version (GDR-STORE-6): the saved state
 * merged into {@code main} as one version commit, stored as the Git tag {@code refs/tags/<collection>/<id>/v<n>}, and
 * both pushed.
 * <p>
 * A finalize runs under the shared side of the clone's maintenance lock, and each of its attempts under the clone's
 * transport lock ({@link RepositoryGuard}), from the fetch to the push of the version reference, so no fetch of another
 * operation of the process prunes the local reference before it is pushed. An attempt fetches through the
 * {@link BranchHold} of the clone, with {@link StoreReferences#FETCH_REF_SPECS} and the credentials of the technical
 * user, pruning what the remote deleted; when the working or collection branch or {@code main} is then held before a
 * commit outside the paths of its key (GDR-STORE-26), the finalize ends as {@link StoreOutcome#REFUSED} with the detail
 * {@code <branch>}{@value BranchHold#HELD_BEFORE}{@code <commit id>}, nothing written or pushed. Otherwise it reads {@code main}, the working or collection branch and the versions of the document once.
 * The number {@code n} is the lowest number above the highest version of the document whose reference name is free
 * ({@link VersionTags#nextNumber()}): a reference below the document's version prefix
 * ({@link StoreReferences#versions}) that is no version, a tag another writer pushed, is no version before this one
 * and only keeps its name; a finalize whose {@code n} would exceed
 * {@link StoreReferences#MAX_VERSION_NUMBER} ends {@link StoreOutcome#REFUSED} with the detail
 * {@value #VERSIONS_EXHAUSTED}, after the fetch and before any merge, reference or push. The message of the version
 * commit is always {@code Finalize <collection>/<id>
 * v<n>}, composed by the store, followed by the {@link IdentityTrailers} of the finalizing user's pseudonym, the
 * checked trailers of the caller's {@link Attestation} (GDR-STORE-13) and, last, the trailer
 * {@value IdentityTrailers#SOURCE_COMMIT} naming the full id of the finalized source commit: the pinned commit, or the
 * tip of the working or collection branch the attempt fetched.
 * <p>
 * A commit on the first-parent chain of {@code main}, after the commit of {@code v<n-1>}, whose first paragraph (the
 * text before the first blank line) is that store-composed subject and that has the shape of a version commit of the
 * document is a version {@code v<n>} whose reference is missing: the attempt creates and pushes only the reference on
 * that commit and never merges again. No trailer is read for that decision, and a save refuses a message whose first
 * paragraph is a finalize subject of its document ({@link #isFinalizeSubject}) or has the form of a finalize subject
 * of any document ({@link #isAnyFinalizeSubject}), onto whichever branch, so no caller-written message can make
 * a save commit a version commit, however it imitates the subject and the trailers. The shape tells a version commit
 * from a commit written before that refusal or by another writer: a per-document version commit has the tip of the
 * working branch at its time as its second parent (or, onto an absent {@code main}, as its only parent with the same
 * tree), reachable from the working branch now; a numbered version commit has at most one parent and changes no path
 * outside the entry. Such a repair of an {@link StoreOutcome#INCOMPLETE} finalize reports in
 * {@link Version#newerSaveExists()} whether the working or collection branch moved on since the finalized commit, so
 * the caller learns that the version does not hold the latest saved state. Otherwise the attempt merges in core: for a
 * per-document collection {@link InCoreMerger} merges the working branch into {@code main}, and the version commit has
 * the tip of {@code main} and the tip of the working branch as its parents and the edits from the tree of {@code main}
 * to the merged tree; for a numbered collection only the paths of the entry ({@link DocumentPaths}) are taken from the
 * collection branch onto {@code main}, the only parent, a path-level copy with conflict check: every path the copy
 * would change is first compared on {@code main} with the commit of the previous version {@code v<n-1>} (with the
 * empty tree for the first version), and a path {@code main} changed since ends the finalize with the passed-on
 * {@link GitOutcome#CONFLICT} naming the number of such paths, nothing written. Every changed file keeps its mode, so
 * an executable file or a symbolic link of the source stays one ({@link GitTreeEdit.Mode}). A path the finalize would
 * set to a gitlink (a submodule entry, mode {@code 160000}), and onto an absent {@code main} a gitlink anywhere in the
 * tree of the working branch the version commit keeps, ends the finalize with {@link StoreOutcome#MALFORMED} and the
 * detail {@value #GITLINK}, before any blob is read: {@link GitTreeEdit.Mode} carries no gitlink, so {@code git-core}
 * cannot write one. A path the finalize would write or delete, and onto an absent {@code main} any path, whose name is
 * no UTF-8 ends it the same way with {@value #NOT_UTF_8}: the edits carry a path as text, which would give the file
 * another name. A version of a per-document collection holds the paths of its document only ({@link DocumentPaths}):
 * where the merge would change another path of {@code main}, or the tree of the working branch holds another path while
 * {@code main} is absent, the finalize ends with {@link StoreOutcome#REFUSED} and the detail
 * {@code <branch>: <number>}{@value #OUTSIDE_DOCUMENT}, nothing written, so a commit that reached the working branch
 * past the application brings no such path onto {@code main}. A conflicting merge ends the finalize with the passed-on {@link GitOutcome#CONFLICT} naming the
 * number of conflicting paths. The commit is written by {@link InCoreWriter} with the author and committer of
 * {@link CommitIdentities}, the trailers, and the signing of {@link CommitSignatures} (GDR-STORE-12); {@link #metadata}
 * is the one place that builds its metadata. The signing is prepared at most once per finalize, by the first attempt
 * that writes a version commit, and re-used by the later ones, so the public key is fetched once and a finalize that
 * only pushes a missing reference never asks the source; a source that refuses or cannot be reached ends the finalize
 * with {@link StoreOutcome#REFUSED} or {@link StoreOutcome#UNAVAILABLE} after the fetch of that attempt and before
 * anything is written, and a signature that fails while an attempt writes its commit ends it with the outcome of the
 * source, nothing pushed. A written version commit is checked by {@link BranchHold#beforePush} before its local
 * reference is written and before anything is pushed: a version commit outside the paths the allowed signers list for
 * the store's own key, compared with each of its parents, or one above {@link ExplicitSave#BLOB_LIMIT} while a key is
 * restricted, ends the finalize as {@link StoreOutcome#REFUSED} with the
 * detail {@code refs/heads/main}{@value BranchHold#OUTSIDE_OWN_PATHS}, one whose tree is above the bound of a tree the
 * same way with {@code refs/heads/main}{@value BranchHold#TREE_ABOVE_BOUND}, and a version commit whose history the
 * allowed signers, changed since the last hold, would hold with {@code refs/heads/main}{@value
 * BranchHold#HELD_BEFORE}{@code <offending commit id>}; each with no reference written or moved, and a configured
 * allowed-signers file that cannot be read with the result of {@link AllowedSigners#from}.
 * <p>
 * A finalize of a state that is the newest version of the document writes nothing and returns that version
 * ({@link #isNewestVersion}), after it looked for a version whose reference is missing and before it merges: a repeat
 * after an answer that was lost and a second call for one state give one version, and a state that was changed and
 * changed back is the next one. The state is the pinned commit, else the fetched tip of the working or collection
 * branch; a pinned commit that is the newest version is answered so also when the branch moved on since.
 * <p>
 * A finalize may be pinned to a commit, the full id of the commit a save wrote. Then every attempt, after its fetch and
 * before it prepares the signing or writes anything, compares the fetched tip of the working or collection branch with
 * the pinned commit and refuses the finalize with the passed-on {@link GitOutcome#CONFLICT} when they differ, so a
 * lease refusal of {@code main} that is retried after a further save moved the branch is refused as well, not
 * finalized. The merge input of a pinned finalize is the pinned commit itself, not the branch: the second parent and
 * the merged tree of a per-document version, and the entry paths of a numbered one, are those of the pinned commit, so
 * the finalized content is the saved commit even when the branch moves after the fetch of the attempt, because a moved
 * branch cannot change what an object id names. The pin is that comparison of the fetched tip with the saved commit id
 * plus the use of that id as the merge input; it is no lease on the branch reference, and the only compare-and-swap of
 * the finalize is the push of {@code main} against the lease of its fetched tip. The pin guards the writing of a new
 * version commit only: a merged version of the same number whose reference is missing is completed by its reference,
 * as above, whatever the pin, because that finalizes nothing new. The {@link Version} of such a completion names the
 * earlier version commit and its number, not the pinned commit, and its {@link Version#newerSaveExists()} compares the
 * pinned commit, not the fetched tip of the branch, with what that earlier version merged (for a numbered entry, the
 * entry's paths of the pinned commit with those of the version commit): a pinned finalize whose saved commit came after
 * the earlier version gets {@code newerSaveExists} {@code true} also when the branch moved on to yet another commit
 * meanwhile, and one whose saved commit is the merged one gets {@code false} whatever the branch did; a pinned commit the clone does
 * not hold as a commit cannot be the merged one, so it gets {@code true} and fails nothing; the caller with
 * {@code true} finalizes again to make its saved commit the next version. Refusing the completion instead would never end:
 * nothing else completes the earlier reference, so every retry of the pinned finalize would find the same version
 * commit without its reference and be refused again.
 * <p>
 * The local version reference is written by an update that expects it absent and writes no reflog. Then {@code main}
 * is pushed with the lease of the fetched tip (the zero id for an absent {@code main}), and after that the version
 * reference against the zero-id lease. {@code git-core} pushes one reference per call, so the two pushes are not
 * atomic. When the remote refuses the version reference ({@link GitOutcome#LEASE_REFUSED} or
 * {@link GitOutcome#REJECTED}), or its push ends without an answer of the remote ({@link GitOutcome#UNREACHABLE} or
 * {@link GitOutcome#FAILED}), which may have taken it, the attempt fetches that one reference, still under the
 * transport lock, and reads it from the result of that fetch: a reference the remote holds at the version commit,
 * taken from this push or from an earlier attempt, makes the finalize complete ({@link StoreOutcome#OK}); a reference the remote
 * holds at another commit, or a push of the reference that failed for another reason, leaves the finalize
 * {@link StoreOutcome#INCOMPLETE}. A repeated finalize creates the missing reference when its push failed; it does not
 * complete a reference the remote holds at another commit: that reference is no version of the document
 * ({@link VersionTags}), so the repeated finalize takes the next free number. A lease refusal of {@code main} starts the
 * next attempt from the fetch, up to the configured attempts, then the finalize is {@link GitOutcome#REJECTED}.
 * Between two attempts the finalize pauses through its {@link LeasePause}, after the transport lock was released and
 * never after the last attempt, with the bounded backoff of {@link LeasePause#backoff()} by default; a pause that is
 * interrupted sets the interrupt flag again and ends the finalize as {@link GitOutcome#REJECTED} with the detail
 * {@code refs/heads/main: lease refused, retry interrupted}. After the pause the finalize reads the closed flag of the
 * clone: a writer closed while the pause slept ends the finalize as {@link GitOutcome#REJECTED} with the detail
 * {@code refs/heads/main}{@value ExplicitSave#RETRY_CLOSED}, before the next attempt touches the released repository.
 * Every other failure of the push of {@code main}, for
 * example a rejection by a protected branch, ends the finalize at once with its passed-on outcome. Every failure of the
 * push of {@code main}, a lost lease included, deletes the local version reference of the attempt at once, expecting
 * the version commit, that of the last attempt included, best effort: a delete that fails is only logged and leaves the
 * reference, which points at a commit the remote never accepted, to the next pruning fetch; the local {@code main} is
 * not moved, and the unreferenced version commit is left to the garbage collection. No version reference on the remote
 * is ever moved or deleted.
 * <p>
 * After the finalize released every lock, the references its fetches moved in the clone, the version commit its push
 * placed on {@code main} and its pushed version reference are emitted to the {@link StoreEvents} of the writer, so the
 * index refreshes (GDR-STORE-9). An exception of an {@link IndexContributor} or a {@link CommitListener} called by that
 * emission propagates unchanged to the caller of the finalize, whose result is then not returned; what the finalize
 * pushed stays pushed; every index is still called, but after an exception of a contributor for a newly failing
 * document no listener is, and after one of a listener the listeners after it are not ({@link StoreEvents},
 * GDR-STORE-10). The caller's
 * {@link SaveReceipt} holds what was pushed all the same: the key is recorded before anything is fetched, the version
 * commit as soon as {@code main} holds it, before the version reference is pushed, so also for an
 * {@link StoreOutcome#INCOMPLETE} finalize, and the {@link Version} of a complete finalize before the emission.
 * <p>
 * The finalize copies no blob stored whole through memory: every path it takes from the fetched working or collection
 * branch is a {@link GitTreeEdit.PutBlob} by the blob id the source holds, so such a binary of any size is finalized
 * without its bytes being read (GDR-CORE-16). A blob stored as a pack delta is rebuilt in memory by JGit 8.0.0
 * {@code Pack.load} for the type check of {@link RepositoryReader#findBlobSize} (GDR-STORE-27). A fetched commit that JGit 8.0.0 cannot parse, and a tree of one that ends inside an
 * entry, end the attempt as the passed-on {@link GitOutcome#FAILED} naming the class of the exception: every commit
 * parse, commit walk and tree walk of an attempt, the in-core
 * merge of {@code git-core} included, goes through {@link RepositoryReader}, which turns JGit's unchecked parse failure
 * into a {@link org.eclipse.jgit.errors.CorruptObjectException} keeping it as the cause. The version commit is written
 * by {@link InCoreWriter#write}, whose {@code DirCache.read} of JGit 8.0.0 reads every subtree of the first parent
 * ({@code main}, or the source when there is no {@code main}); it runs that read through {@link RepositoryReader}
 * too, so a truncated subtree of it outside the paths the finalize reads ends the finalize as the passed-on
 * {@link GitOutcome#FAILED} with the same exception as cause.
 * <p>
 * A detail names a reference or a field, never a path, a content or a pseudonym, and an exception by its class name
 * ({@link Class#getName()}) only (GDR-NFR-3).
 */
final class DocumentFinalization {

    private static final CuiLogger LOGGER = new CuiLogger(DocumentFinalization.class);

    /** The detail of a key of content without versions. */
    private static final String NO_VERSIONS = "key: content without versions";

    /** The detail of a finalize that would write a gitlink; it names the class of the path, never the path. */
    static final String GITLINK = "entry: a gitlink path cannot be finalized";

    /**
     * The detail of a finalize that would write or delete a file whose name is no UTF-8; it names the class of the
     * path, never the path.
     */
    static final String NOT_UTF_8 = "entry: a name that is not UTF-8 cannot be finalized";

    /**
     * The detail of a finalize that would carry paths outside its document, after the working branch and the number of
     * these paths.
     */
    static final String OUTSIDE_DOCUMENT = " changed paths outside the document";

    /**
     * The detail of a finalize whose next version would exceed {@link StoreReferences#MAX_VERSION_NUMBER}; it names the
     * rule, never the key.
     */
    static final String VERSIONS_EXHAUSTED = "version: the highest version number "
            + StoreReferences.MAX_VERSION_NUMBER + " is reached";

    /** The type of a tree a conversion of {@link RepositoryReader#read} names. */
    private static final String TREE = "tree";

    /** The detail suffix of a numbered finalize whose paths {@code main} changed since the previous version. */
    private static final String CHANGED_ON_MAIN = " paths changed on main since the previous version";

    /**
     * The form of the subject of a finalize of any document: a collection name ({@code [a-z0-9-]+}), an id
     * ({@code [A-Za-z0-9-]+}, which a ULID fits) and a version number.
     */
    private static final Pattern ANY_FINALIZE_SUBJECT = Pattern.compile("Finalize [a-z0-9-]+/[A-Za-z0-9-]+ v\\d+");

    /** The form of a full commit id as the store writes one: 40 lower-case hexadecimal digits. */
    private static final Pattern FULL_COMMIT_ID = Pattern.compile("[0-9a-f]{40}");

    private final ExplicitSave.Clone clone;
    private final RepositoryOperations operations;
    private final TechnicalUser user;
    private final ExplicitSave.Committing committing;
    private final int attempts;
    private final LeasePause pause;
    private final StoreEvents events;
    private final BranchHold hold;
    private final InCoreWriter writer = new InCoreWriter();
    private final InCoreMerger merger = new InCoreMerger();

    /**
     * Creates the finalizing of a clone.
     *
     * @param clone      the bare clone
     * @param operations the repository operations of {@code git-core}, for fetch and push
     * @param user       the technical user, holder of the credentials of every fetch and push
     * @param committing the identities, the signing seam and the clock of the version commits
     * @param attempts   the attempts of a finalize ({@code save.max-attempts}), at least 1
     * @param pause      the pause between two attempts after a lost lease of {@code main}
     * @param events     the notification seam of the writer, told of the moved references after the locks were
     *                   released
     * @param hold       the hold of the branches of the clone, through which every attempt fetches (GDR-STORE-26)
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if {@code attempts} is less than 1
     */
    // the seams of one finalize, each a part of the clone the opening builds once
    @SuppressWarnings("java:S107")
    DocumentFinalization(ExplicitSave.Clone clone, RepositoryOperations operations, TechnicalUser user,
            ExplicitSave.Committing committing, int attempts, LeasePause pause, StoreEvents events, BranchHold hold) {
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
     * Finalizes a document or numbered entry into its next version.
     *
     * @param author           the author of the version commit, the user who finalizes
     * @param identity         the checked trailers of the caller's attestation, written after {@code Actor}, and
     *                         whether it was marked as verified
     * @param key              the document or entry
     * @param expectedCommitId the full commit id the working or collection branch must point to on every attempt that
     *                         writes a version commit, which is then the merge input; {@code null} to finalize the tip
     *                         of the branch as each attempt finds it. It is not compared when the attempt only
     *                         completes the missing reference of a merged version of the same number; there it is what
     *                         {@link Version#newerSaveExists()} compares with the version
     * @param receipt          the receipt of the call: the key is recorded before anything is fetched, the version
     *                         commit once {@code main} holds it, and the {@link Version} of a complete finalize, each
     *                         before the events of the finalize are emitted
     * @return {@link StoreOutcome#OK} with the {@link Version}, also when the remote refused the version reference
     *         because it already holds it at the version commit, and also when the attempt only completed the missing
     *         reference of a merged version, whose commit the {@link Version} then names, pinned or not, with
     *         {@link Version#newerSaveExists()} {@code true} when the pinned commit, or without a pin the branch, moved
     *         on since that version;
     *         {@link StoreOutcome#INCOMPLETE} when {@code main} moved and the version reference is missing or held at
     *         another commit; {@link StoreOutcome#MALFORMED} for content without versions, an invalid pseudonym, an
     *         expected commit id that is no full commit id, a gitlink among the paths ({@value #GITLINK}) or a name
     *         that is no UTF-8 among them ({@value #NOT_UTF_8}); {@link StoreOutcome#REFUSED} with
     *         {@code <branch>: <number>}{@value #OUTSIDE_DOCUMENT} for a working branch that would change paths
     *         outside its document, nothing written;
     *         {@link StoreOutcome#REFUSED} with {@value #VERSIONS_EXHAUSTED} when the next version would exceed
     *         {@link StoreReferences#MAX_VERSION_NUMBER}, nothing written; {@link StoreOutcome#REFUSED} with
     *         {@code <branch>}{@value BranchHold#HELD_BEFORE}{@code <commit id>} for a held branch and with
     *         {@code refs/heads/main}{@value BranchHold#OUTSIDE_OWN_PATHS} for a version commit outside the paths of
     *         the store's own key or {@code refs/heads/main}{@value BranchHold#TREE_ABOVE_BOUND} for one whose tree is
     *         above the bound, nothing pushed;
     *         {@link StoreOutcome#REFUSED} or {@link StoreOutcome#UNAVAILABLE} of the signing key source; the
     *         passed-on {@link GitOutcome#NOT_FOUND} for a missing working or collection branch,
     *         {@link GitOutcome#CONFLICT} for a conflicting merge, a branch that no longer points to the expected
     *         commit, or a numbered entry whose paths {@code main} changed since the previous version,
     *         {@link GitOutcome#REJECTED} for a rejected push of {@code main}, after every attempt lost its lease, when
     *         the pause after a lost lease was interrupted or when the writer was closed during that pause
     *         ({@value ExplicitSave#RETRY_CLOSED}), or the passed-on outcome that ended the finalize, for
     *         example {@link GitOutcome#UNREACHABLE}. An exception of an index contributor or a commit listener called
     *         after the locks were released propagates unchanged
     * @throws NullPointerException if {@code author}, {@code identity} or {@code key} is {@code null}
     */
    StoreResult<Version> finalizeVersion(Author author, IdentityTrailers.Checked identity, DocumentKey key,
            @Nullable String expectedCommitId, SaveReceipt receipt) {
        Objects.requireNonNull(author, "author");
        Objects.requireNonNull(identity, "identity");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(receipt, "receipt");
        receipt.recordKey(key);
        String source = StoreReferences.target(key);
        if (key.collection().kind() == DocumentCollection.Kind.MAIN
                || key.collection().kind() == DocumentCollection.Kind.PER_KEY) {
            return report(source, StoreResult.of(StoreOutcome.MALFORMED, NO_VERSIONS));
        }
        if (!StoreReferences.isPseudonym(author.pseudonym())) {
            return report(source, StoreResult.of(StoreOutcome.MALFORMED, StoreReferences.INVALID_PSEUDONYM));
        }
        if (expectedCommitId != null && !FULL_COMMIT_ID.matcher(expectedCommitId).matches()) {
            return report(source, StoreResult.of(StoreOutcome.MALFORMED, "expectedCommitId: not a full commit id"));
        }
        @Nullable ObjectId pinned = expectedCommitId == null ? null : ObjectId.fromString(expectedCommitId);
        var request = new Request(author, identity, key, source, pinned, new ArrayList<>(), receipt);
        RepositoryGuard guard = clone.guard();
        // the moves the fetch of an attempt made reach the observers also when the signing key source throws
        try (var _ = events.emission(request.updates())) {
            StoreResult<Version> result = report(source, guard.shared(() -> attempts(request)));
            // recorded before the emission closes, so the caller holds the version when an observer throws there
            if (result.isOk()) {
                receipt.recordVersion(Objects.requireNonNull(result.value()));
            }
            return result;
        }
    }

    /**
     * Runs the attempts of a finalize, each under the transport lock; the signing is prepared by the first attempt that
     * writes a version commit and re-used by the later ones.
     */
    private StoreResult<Version> attempts(Request request) {
        CommitSignatures.Lazy signing = committing.signatures().lazy(request.source());
        for (int attempt = 1; attempt <= attempts; attempt++) {
            Optional<StoreResult<Version>> done = clone.guard().transport(() -> attempt(request, signing));
            if (done.isPresent()) {
                return done.get();
            }
            LOGGER.debug("A finalize in %s lost its lease on %s, its local version reference deleted, attempt %s of %s",
                    clone.alias(), StoreReferences.MAIN, attempt, attempts);
            // the pause runs after the transport lock was released and never after the last attempt
            if (attempt < attempts) {
                if (!pause.pause(attempt)) {
                    return passedOn(GitOutcome.REJECTED, StoreReferences.MAIN + ExplicitSave.RETRY_INTERRUPTED);
                }
                // a close during the pause released the repository: the next attempt would touch it
                if (clone.isClosed()) {
                    return passedOn(GitOutcome.REJECTED, StoreReferences.MAIN + ExplicitSave.RETRY_CLOSED);
                }
            }
        }
        return passedOn(GitOutcome.REJECTED,
                StoreReferences.MAIN + ": lease refused on every attempt (" + attempts + ")");
    }

    /**
     * Runs one attempt: fetches, reads the state once, then pushes the missing reference of a merged version, or
     * merges, writes the reference and pushes.
     *
     * @return the result of the finalize, or empty when the push of {@code main} lost its lease and the next attempt
     *         starts from the fetch
     */
    private Optional<StoreResult<Version>> attempt(Request request, CommitSignatures.Lazy lazySigning) {
        Repository repository = clone.repository();
        try {
            // the fault of another branch does not end the finalize; one of the source or of main does
            var fetched = hold.fetchFor(request.updates(), request.source(), StoreReferences.MAIN);
            if (!fetched.isOk()) {
                return Optional.of(new StoreResult<>(fetched.outcome(), null, fetched.detail()));
            }
            // a held branch is no lease the remote would accept, and its version would merge unchecked commits
            for (String branch : List.of(request.source(), StoreReferences.MAIN)) {
                Optional<StoreWriter.HeldBranch> held = hold.held(branch);
                if (held.isPresent()) {
                    LOGGER.debug("A finalize in %s is refused: a branch is held", clone.alias());
                    return Optional.of(StoreResult.of(StoreOutcome.REFUSED, BranchHold.refusal(held.get())));
                }
            }
            @Nullable ObjectId main = tip(repository, StoreReferences.MAIN);
            @Nullable ObjectId source = tip(repository, request.source());
            if (source == null) {
                return Optional.of(passedOn(GitOutcome.NOT_FOUND, request.source() + ": not found"));
            }
            Versions versions = versions(repository, request.key());
            if (versions.next() > StoreReferences.MAX_VERSION_NUMBER) {
                LOGGER.debug("A finalize in %s is refused: the highest version number is reached", clone.alias());
                return Optional.of(StoreResult.of(StoreOutcome.REFUSED, VERSIONS_EXHAUSTED));
            }
            int number = (int) versions.next();
            String reference = StoreReferences.version(request.key(), number);
            String message = message(request.key(), number);
            @Nullable ObjectId merged = main == null ? null
                    : mergedVersion(repository, main, versions.previous(), message, request.key(), source);
            if (merged != null) {
                LOGGER.debug("A version in %s is on %s without its reference; pushing the reference only",
                        clone.alias(), StoreReferences.MAIN);
                // the version commit is on main already, so it is recorded in the receipt first: also when the
                // comparison below fails or the reference is not created
                request.receipt().recordCommit(merged.name());
                // a pinned finalize asks whether its saved commit is newer than the version, not the branch tip
                @Nullable ObjectId pinned = request.pinned();
                ObjectId compared = pinned == null ? source : pinned;
                boolean newerSaveExists = movedOn(repository, merged, request.key(), compared);
                return Optional.of(referenceAndPush(request, merged, reference, number, newerSaveExists));
            }
            // the state asked for is the newest version already: a repeat after a lost answer, or a second call
            VersionTags.@Nullable VersionTag newest = versions.latest();
            if (newest != null && isNewestVersion(repository, newest.commit(), request, source)) {
                LOGGER.debug("A finalize in %s finds its state as the newest version; nothing written",
                        clone.alias());
                request.receipt().recordCommit(newest.commit().name());
                return Optional.of(StoreResult.ok(
                        new Version(newest.reference(), newest.commit().name(), newest.number(), false)));
            }
            @Nullable ObjectId baseline = main == null ? versions.previous()
                    : baseline(repository, main, versions.previous(), request.key(), source);
            return checkedAndWritten(request,
                    new Attempt(main, source, baseline, number, reference, message), lazySigning);
        } catch (IOException e) {
            String type = e.getClass().getName();
            LOGGER.debug("I/O failure of a finalize in %s: %s", clone.alias(), type);
            return Optional.of(passedOn(GitOutcome.FAILED, request.source() + ": " + type));
        }
    }

    /**
     * Writes a new version commit after the pin check: a pinned finalize whose branch no longer points to the pinned
     * commit is refused before the signing is prepared and before anything is written; otherwise the signing is
     * prepared and the pinned commit itself, which equals the fetched tip, is the merge input.
     *
     * @return the result of the finalize, or empty when the push of {@code main} lost its lease
     */
    private Optional<StoreResult<Version>> checkedAndWritten(Request request, Attempt state,
            CommitSignatures.Lazy lazySigning) throws IOException {
        @Nullable ObjectId pinned = request.pinned();
        if (pinned != null && !pinned.equals(state.source())) {
            LOGGER.debug("A pinned finalize in %s is refused: the branch moved", clone.alias());
            return Optional.of(passedOn(GitOutcome.CONFLICT,
                    request.source() + ": no longer points to the saved commit"));
        }
        var prepared = lazySigning.get();
        if (!prepared.isOk()) {
            return Optional.of(new StoreResult<>(prepared.outcome(), null, prepared.detail()));
        }
        // A pinned finalize merges the pinned commit itself: an object id names one commit, whatever the branch does
        // after this attempt's fetch.
        Attempt input = pinned == null ? state
                : new Attempt(state.main(), pinned, state.previous(), state.number(), state.reference(),
                state.message());
        return mergeAndPush(request, input, Objects.requireNonNull(prepared.value()));
    }

    /**
     * Writes the signed version commit, writes its reference and pushes {@code main} with the lease of the fetched tip,
     * then the reference. Every failure of the push of {@code main}, a lost lease included, deletes the local reference
     * again.
     *
     * @return the result of the finalize, or empty when the push of {@code main} lost its lease
     */
    private Optional<StoreResult<Version>> mergeAndPush(Request request, Attempt state,
            CommitSignatures.Prepared signing) throws IOException {
        Repository repository = clone.repository();
        StoreResult<List<GitTreeEdit>> edits = versionEdits(repository, request, state);
        if (!edits.isOk()) {
            return Optional.of(new StoreResult<>(edits.outcome(), null, edits.detail()));
        }
        GitResult<String> written = writer.write(repository, parents(request.key(), state),
                metadata(request.author(), request.identity(), state.message(), state.source(), signing),
                Objects.requireNonNull(edits.value()));
        if (!written.isOk()) {
            Optional<StoreResult<Version>> unsigned = committing.signatures().outcomeOf(written, signing,
                    request.source());
            return Optional.of(unsigned.orElseGet(() -> notWritten(written.outcome(), written.detail())));
        }
        ObjectId commit = ObjectId.fromString(Objects.requireNonNull(written.value()));
        // a version commit the hold of every other instance would hold main before is never published; checked
        // before the local version reference is written, so none points at it
        var checked = hold.beforePush(StoreReferences.MAIN, commit);
        if (!checked.isOk()) {
            return Optional.of(new StoreResult<>(checked.outcome(), null, checked.detail()));
        }
        Optional<String> refusal = Objects.requireNonNull(checked.value());
        if (refusal.isPresent()) {
            LOGGER.debug("A finalize in %s is refused: its version commit or its history would be held",
                    clone.alias());
            return Optional.of(StoreResult.of(StoreOutcome.REFUSED, refusal.get()));
        }
        if (!createReference(repository, state.reference(), commit)) {
            return Optional.of(passedOn(GitOutcome.REJECTED, state.reference() + ": exists"));
        }
        @Nullable ObjectId main = state.main();
        ObjectId lease = main == null ? ObjectId.zeroId() : main;
        var pushed = operations.push(PushInput.builder().root(clone.gitDir()).remote(StoreReferences.ORIGIN)
                .localRef(commit.name()).remoteRef(StoreReferences.MAIN).expectedRemoteHead(lease.name())
                .credentials(user.credentials()).build());
        if (!pushed.isOk()) {
            // no local version reference may point at a commit the remote never accepted, the last lost lease included
            deleteReference(repository, state.reference(), commit);
            return pushed.outcome() == GitOutcome.LEASE_REFUSED ? Optional.empty()
                    : Optional.of(StoreResult.passOn(pushed));
        }
        request.updates().add(StoreEvents.Update.pushed(StoreReferences.MAIN, lease.name(), commit.name()));
        try {
            hold.pushed(StoreReferences.MAIN, commit);
        } catch (IOException e) {
            // the accepted push stays: main moves on below, the next fetch writes the fetched reference of main from
            // the remote, and an open before it records main's tip as fetched (BranchHold.open)
            LOGGER.debug("The fetched reference of main in %s was not moved: %s", clone.alias(),
                    e.getClass().getName());
        }
        moveMain(repository, lease, commit);
        return Optional.of(pushReference(request, state.reference(), commit, state.number(), false));
    }

    /**
     * Creates the missing local reference of a merged version and pushes it. The caller has recorded the version
     * commit, which is on {@code main} already, in the receipt before it compared the saved commit with the version.
     */
    private StoreResult<Version> referenceAndPush(Request request, ObjectId commit, String reference, int number,
            boolean newerSaveExists) throws IOException {
        if (!createReference(clone.repository(), reference, commit)) {
            return passedOn(GitOutcome.REJECTED, reference + ": exists");
        }
        return pushReference(request, reference, commit, number, newerSaveExists);
    }

    /**
     * Pushes the version reference against the zero-id lease. A push that is refused, or that ends without an answer
     * of the remote, reads the remote reference by a fetch of that one reference, under the transport lock the attempt
     * holds: at the version commit the finalize is complete, and a push without an answer is then emitted as pushed;
     * otherwise, after {@code main} moved on the remote, a failure is {@link StoreOutcome#INCOMPLETE}.
     */
    private StoreResult<Version> pushReference(Request request, String reference, ObjectId commit, int number,
            boolean newerSaveExists) {
        // main holds the version commit: an INCOMPLETE finalize leaves the caller that commit
        request.receipt().recordCommit(commit.name());
        var pushed = operations.push(PushInput.builder().root(clone.gitDir()).remote(StoreReferences.ORIGIN).localRef(commit.name())
                .remoteRef(reference).expectedRemoteHead(ObjectId.zeroId().name()).credentials(user.credentials())
                .build());
        if (pushed.isOk()) {
            request.updates().add(StoreEvents.Update.pushed(reference, ObjectId.zeroId().name(), commit.name()));
            return StoreResult.ok(new Version(reference, commit.name(), number, newerSaveExists));
        }
        // a refusal can mean that the remote holds the reference already, and a transport failure can have lost the
        // answer of a push the remote took (GDR-CORE-7): the remote is asked, never assumed
        boolean asked = switch (pushed.outcome()) {
            case LEASE_REFUSED, REJECTED, UNREACHABLE, FAILED -> true;
            default -> false;
        };
        if (asked && remoteReferenceAt(request, reference, commit)) {
            LOGGER.debug("A version reference in %s was not acknowledged, and the remote holds it at the version commit",
                    clone.alias());
            if (pushed.outcome() == GitOutcome.UNREACHABLE || pushed.outcome() == GitOutcome.FAILED) {
                // the remote took this push: the listeners and the indexes learn the version as after an answered one
                request.updates().add(StoreEvents.Update.pushed(reference, ObjectId.zeroId().name(), commit.name()));
            }
            return StoreResult.ok(new Version(reference, commit.name(), number, newerSaveExists));
        }
        LOGGER.debug("The push of a version reference in %s failed: %s", clone.alias(), pushed.outcome());
        LOGGER.warn(GitStoreLogMessages.WARN.FINALIZE_INCOMPLETE, clone.alias(), reference, commit.name());
        return StoreResult.of(StoreOutcome.INCOMPLETE, reference + ": not pushed (" + pushed.outcome().name() + ")");
    }

    /**
     * Whether the remote holds the version reference at the commit: the result of a fetch of that one reference into
     * the local reference, so the clone mirrors the remote reference afterwards. A failed fetch, a reference the remote
     * lacks among it, is no evidence and answers {@code false}.
     */
    private boolean remoteReferenceAt(Request request, String reference, ObjectId commit) {
        var fetched = operations.fetch(FetchInput.builder().root(clone.gitDir()).remote(StoreReferences.ORIGIN)
                .refSpecs(List.of("+" + reference + ":" + reference)).credentials(user.credentials()).prune(false)
                .build());
        if (!fetched.isOk()) {
            LOGGER.debug("A refused version reference in %s was not fetched: %s", clone.alias(), fetched.outcome());
            return false;
        }
        StoreEvents.fetched(fetched.value(), request.updates());
        try {
            return commit.equals(tip(clone.repository(), reference));
        } catch (IOException e) {
            LOGGER.debug("A fetched version reference in %s was not read: %s", clone.alias(), e.getClass().getName());
            return false;
        }
    }

    /** The parents of the version commit: {@code main} and, for a per-document collection, the working branch. */
    private static List<String> parents(DocumentKey key, Attempt state) {
        @Nullable ObjectId main = state.main();
        if (key.collection().kind() == DocumentCollection.Kind.NUMBERED) {
            return main == null ? List.of() : List.of(main.name());
        }
        return main == null ? List.of(state.source().name()) : List.of(main.name(), state.source().name());
    }

    /**
     * The edits of the version commit: for a per-document collection those from {@code main} to the merge of the
     * working branch into it (none onto an absent {@code main}, whose version commit keeps the tree of the working
     * branch, so that whole tree is checked as a change of an empty one), for a numbered
     * collection the entry's paths of the collection branch onto {@code main}, each first checked against the previous
     * version.
     *
     * @return {@link StoreOutcome#OK} with the edits; the refusal of a changed path ({@link #changes}); or the
     *         passed-on {@link GitOutcome#CONFLICT} of a conflicting merge or of entry paths {@code main} changed since
     *         the previous version, or the passed-on outcome of a merge that did not run
     */
    private StoreResult<List<GitTreeEdit>> versionEdits(Repository repository, Request request, Attempt state)
            throws IOException {
        @Nullable ObjectId main = state.main();
        if (request.key().collection().kind() == DocumentCollection.Kind.NUMBERED) {
            return entryEdits(repository, request, state);
        }
        if (main == null) {
            // the version commit keeps the tree of the working branch, so that whole tree is what is finalized
            var changes = changes(repository, null, commitTree(repository, state.source()), request);
            return changes.isOk() ? StoreResult.ok(List.of())
                    : new StoreResult<>(changes.outcome(), null, changes.detail());
        }
        // the merger of git-core parses both tips and walks their history to the merge base
        MergeResult merge = RepositoryReader.read(state.source(), "commit",
                () -> merger.merge(repository, main.name(), state.source().name()));
        return switch (merge) {
            case MergeResult.Merged(String treeId) -> puts(
                    changes(repository, commitTree(repository, main), ObjectId.fromString(treeId), request));
            case MergeResult.Conflicting(List<String> paths) -> passedOn(GitOutcome.CONFLICT,
                    request.source() + ": " + paths.size() + " conflicting paths");
            case MergeResult.NotMerged(GitOutcome outcome, String reason) -> notWritten(outcome, reason);
        };
    }

    /**
     * A version commit that was not written, or a merge for it that was not made: refused when a tree would be above
     * the bound, else the outcome passed on.
     */
    private static <V> StoreResult<V> notWritten(GitOutcome outcome, @Nullable String detail) {
        return BoundedTrees.refusedByBound(outcome, detail)
                ? StoreResult.of(StoreOutcome.REFUSED, StoreReferences.MAIN + BranchHold.TREE_ABOVE_BOUND)
                : new StoreResult<>(new StoreResult.PassedOn(outcome), null, detail);
    }

    /**
     * The metadata of a version commit, built in this one place: author and committer of {@link CommitIdentities},
     * the store-composed subject followed by the identity trailers and, last, the trailer
     * {@value IdentityTrailers#SOURCE_COMMIT} with the full id of the finalized source commit, and the signing prepared
     * for the finalize. The store-composed subject is not checked by {@link IdentityTrailers#checkMessage}.
     */
    private GitCommitMetadata metadata(Author author, IdentityTrailers.Checked identity, String subject,
            ObjectId source, CommitSignatures.Prepared signing) {
        var now = committing.clock().instant();
        CommitIdentities identities = committing.identities();
        String message = Objects.requireNonNull(IdentityTrailers.append(subject, author.pseudonym(), identity,
                        source.name()).value(),
                "the pseudonym was checked before the attempts");
        return new GitCommitMetadata(identities.author(author, now), identities.committer(now), message,
                signing.signing());
    }

    /**
     * The edits that take the entry's paths of the collection branch onto {@code main}, a path-level copy with conflict
     * check: every path the copy changes must be on {@code main} as it was in the previous version (absent before the
     * first version), else {@code main} changed it since and the finalize ends with a conflict. The paths are compared
     * by mode and object id, before any blob is read.
     */
    private static StoreResult<List<GitTreeEdit>> entryEdits(Repository repository, Request request, Attempt state)
            throws IOException {
        @Nullable ObjectId main = state.main();
        @Nullable ObjectId mainTree = main == null ? null : commitTree(repository, main);
        var changes = changes(repository, mainTree, commitTree(repository, state.source()), request);
        if (!changes.isOk()) {
            return new StoreResult<>(changes.outcome(), null, changes.detail());
        }
        List<Change> changed = Objects.requireNonNull(changes.value());
        @Nullable ObjectId previous = state.previous();
        @Nullable ObjectId previousTree = previous == null ? null : commitTree(repository, previous);
        int changedOnMain = 0;
        for (Change change : changed) {
            if (!sameEntry(repository, change.path(), mainTree, previousTree)) {
                changedOnMain++;
            }
        }
        if (changedOnMain > 0) {
            return passedOn(GitOutcome.CONFLICT, request.source() + ": " + changedOnMain + CHANGED_ON_MAIN);
        }
        return puts(changes);
    }

    /** Whether a path has the same mode and object id in two trees, an absent tree or path counting as absent. */
    private static boolean sameEntry(Repository repository, String path, @Nullable ObjectId one,
            @Nullable ObjectId other) throws IOException {
        return Objects.equals(entry(repository, path, one), entry(repository, path, other));
    }

    /**
     * The raw mode and object id of a path in a tree; {@code null} when the tree or the path is absent. The raw mode, as
     * {@link #walkChanges} compares it, so a change of only the permission bits on {@code main}, such as {@code 100666}
     * for {@code 100644}, is a change of the path.
     */
    private static @Nullable Entry entry(Repository repository, String path, @Nullable ObjectId tree)
            throws IOException {
        if (tree == null) {
            return null;
        }
        // the path lookups of the one reader: empty for a path the tree does not hold, a tree that ends inside an entry
        // as its CorruptObjectException
        try (ObjectReader objects = repository.newObjectReader()) {
            OptionalInt rawMode = RepositoryReader.findRawMode(objects, path, tree);
            if (rawMode.isEmpty()) {
                return null;
            }
            Optional<ObjectId> id = RepositoryReader.findObjectId(objects, path, tree);
            return id.isEmpty() ? null : new Entry(rawMode.getAsInt(), id.get());
        }
    }

    /**
     * The changed paths from one tree to another: a put of every file that differs or is new, a delete of every file
     * the second tree lacks. Of a numbered collection, whose branch its entries share, only the paths that belong to
     * the entry are taken; for a per-document collection a changed path outside the document ends the finalize. No blob
     * is read.
     *
     * @return {@link StoreOutcome#OK} with the changes; {@link StoreOutcome#MALFORMED} with {@value #GITLINK} for a put
     *         of a gitlink and with {@value #NOT_UTF_8} for a changed name that is no UTF-8;
     *         {@link StoreOutcome#REFUSED} with the branch and the number of the changed paths outside the document
     */
    private static StoreResult<List<Change>> changes(Repository repository, @Nullable ObjectId from, ObjectId to,
            Request request) throws IOException {
        return RepositoryReader.read(to, TREE, () -> walkChanges(repository, from, to, request));
    }

    /** The walk of {@link #changes}, whose tree reads {@link #changes} converts. */
    private static StoreResult<List<Change>> walkChanges(Repository repository, @Nullable ObjectId from, ObjectId to,
            Request request) throws IOException {
        DocumentKey key = request.key();
        boolean shared = key.collection().kind() == DocumentCollection.Kind.NUMBERED;
        int outside = 0;
        List<Change> changes = new ArrayList<>();
        try (TreeWalk walk = RepositoryReader.treeWalk(repository)) {
            if (from == null) {
                walk.addTree(new EmptyTreeIterator());
            } else {
                walk.addTree(from);
            }
            walk.addTree(to);
            walk.setRecursive(true);
            while (walk.next()) {
                String path = walk.getPathString();
                int mode = walk.getRawMode(1);
                boolean unchanged = walk.getRawMode(0) == mode && walk.idEqual(0, 1);
                boolean belongs = DocumentPaths.belongs(key, path);
                if (unchanged || shared && !belongs) {
                    continue;
                }
                @Nullable String refusal = refusal(path, walk.getRawPath(), mode);
                if (refusal != null) {
                    LOGGER.debug("A finalize ends at a changed path: %s", refusal);
                    return StoreResult.of(StoreOutcome.MALFORMED, refusal);
                }
                if (!belongs) {
                    outside++;
                }
                changes.add(new Change(path, mode == FileMode.MISSING.getBits() ? null : walk.getObjectId(1), mode));
            }
        }
        if (outside > 0) {
            return StoreResult.of(StoreOutcome.REFUSED, request.source() + ": " + outside + OUTSIDE_DOCUMENT);
        }
        return StoreResult.ok(changes);
    }

    /** The detail of a changed path no edit can carry, a gitlink or a name that is no UTF-8; {@code null} for another. */
    private static @Nullable String refusal(String path, byte[] rawPath, int mode) {
        if (FileMode.GITLINK.equals(mode)) {
            return GITLINK;
        }
        return Arrays.equals(Constants.encode(path), rawPath) ? null : NOT_UTF_8;
    }

    /**
     * The edits of the changes: a {@link GitTreeEdit.PutBlob} of every put by the blob id the source tree holds, keeping
     * its mode, and a delete as a delete. No blob is read: the version commit references the blobs the source holds,
     * so a binary of any size is finalized without being held in memory (GDR-CORE-16).
     */
    private static StoreResult<List<GitTreeEdit>> puts(StoreResult<List<Change>> changes) {
        if (!changes.isOk()) {
            return new StoreResult<>(changes.outcome(), null, changes.detail());
        }
        List<GitTreeEdit> edits = new ArrayList<>();
        for (Change change : Objects.requireNonNull(changes.value())) {
            @Nullable ObjectId blob = change.blob();
            if (blob == null) {
                edits.add(new GitTreeEdit.Delete(change.path()));
            } else {
                edits.add(new GitTreeEdit.PutBlob(change.path(), blob.name(), mode(change.mode())));
            }
        }
        return StoreResult.ok(edits);
    }

    /**
     * The mode of the put of a source entry, so the finalize and the save keep an executable file and a symbolic link
     * as the source tree holds them; every other blob is a regular file. A gitlink is no blob and never reaches this
     * method: the finalize refuses one as {@link StoreOutcome#MALFORMED} and the view of a save step reports no mode for
     * one ({@link SaveStep.Attempt#mode}).
     *
     * @param rawMode the raw mode of the tree entry
     * @return the mode of the put
     */
    static GitTreeEdit.Mode mode(int rawMode) {
        if (FileMode.EXECUTABLE_FILE.equals(rawMode)) {
            return GitTreeEdit.Mode.EXECUTABLE_FILE;
        }
        if (FileMode.SYMLINK.equals(rawMode)) {
            return GitTreeEdit.Mode.SYMLINK;
        }
        return GitTreeEdit.Mode.REGULAR_FILE;
    }

    /**
     * The commit of a merged version {@code v<n>} whose reference is missing: the first commit on the first-parent
     * chain of {@code main}, after the commit of {@code v<n-1>}, whose first paragraph is the store-composed subject of
     * {@code v<n>} and that has the shape of a version commit of the document ({@link #versionShaped}), so a commit of
     * an ordinary save that merely uses the subject, with or without imitated trailers, is never taken for it. The
     * trailers after the first paragraph are never read.
     */
    private static @Nullable ObjectId mergedVersion(Repository repository, ObjectId main, @Nullable ObjectId previous,
            String subject, DocumentKey key, ObjectId source) throws IOException {
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            RevCommit commit = RepositoryReader.parseCommit(walk, main);
            while (commit != null && !commit.equals(previous)) {
                walk.parseBody(commit);
                if (subject.equals(firstParagraph(commit.getFullMessage()))
                        && versionShaped(repository, commit, key, source)) {
                    return commit.copy();
                }
                commit = commit.getParentCount() == 0 ? null : RepositoryReader.parseCommit(walk, commit.getParent(0));
            }
            return null;
        }
    }

    /**
     * The commit the paths of a numbered entry on {@code main} are compared with ({@link #entryEdits}): the commit of
     * the latest version, or a later version commit of the entry on {@code main} that can have no reference. A
     * finalize whose push of the reference failed leaves its version commit on {@code main}; when another Git tag
     * then takes the name of that reference, the next finalize takes a later number
     * ({@link VersionTags#nextNumber()}) and finds no commit of that number, so what {@code main} holds of the entry
     * is what that commit wrote and not what the latest version holds. The commit is found as
     * {@link #mergedVersion} finds one: on the first-parent chain of {@code main} after the latest version, with the
     * subject of a finalize of the entry and the shape of a version commit. A per-document collection merges and
     * compares no paths, so its baseline is the latest version.
     */
    private static @Nullable ObjectId baseline(Repository repository, ObjectId main, @Nullable ObjectId previous,
            DocumentKey key, ObjectId source) throws IOException {
        if (key.collection().kind() != DocumentCollection.Kind.NUMBERED) {
            return previous;
        }
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            RevCommit commit = RepositoryReader.parseCommit(walk, main);
            while (commit != null && !commit.equals(previous)) {
                walk.parseBody(commit);
                if (isFinalizeSubject(key, commit.getFullMessage()) && versionShaped(repository, commit, key, source)) {
                    return commit.copy();
                }
                commit = commit.getParentCount() == 0 ? null : RepositoryReader.parseCommit(walk, commit.getParent(0));
            }
            return previous;
        }
    }

    /**
     * Whether the first paragraph of a message is the subject of a finalize of the document, {@code Finalize
     * <collection>/<id> v<digits>}. The save refuses such a message ({@link ExplicitSave}), so no save commit can be
     * taken for a version commit whose reference is missing.
     *
     * @param key     the document or entry
     * @param message the commit message
     * @return whether the message carries a finalize subject of the key
     */
    static boolean isFinalizeSubject(DocumentKey key, String message) {
        String first = firstParagraph(message);
        String prefix = subjectPrefix(key);
        if (first.length() <= prefix.length() || !first.startsWith(prefix)) {
            return false;
        }
        for (int index = prefix.length(); index < first.length(); index++) {
            char c = first.charAt(index);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether the first paragraph of a message has the form of the subject of a finalize of any document,
     * {@code Finalize <collection>/<id> v<digits>} with a collection name and an id of their alphabets. Every version
     * commit lands on {@code main}, and the first one of a repository without {@code main} brings the commits of its
     * working branch onto the first-parent chain of {@code main}, so every save refuses such a message whatever its
     * own key and its target ({@link ExplicitSave}): no save commit on {@code main} can be taken for a version commit
     * whose reference is missing, and none carries the subject a version tag of another document names
     * ({@link VersionTags}).
     *
     * @param message the commit message
     * @return whether the message carries the subject of a finalize of some document
     */
    static boolean isAnyFinalizeSubject(String message) {
        return ANY_FINALIZE_SUBJECT.matcher(firstParagraph(message)).matches();
    }

    /** The text of a commit message before its first blank line, stripped. */
    static String firstParagraph(String message) {
        int blank = message.indexOf("\n\n");
        return (blank < 0 ? message : message.substring(0, blank)).strip();
    }

    /**
     * Whether a commit has the shape a finalize of the document writes. For a per-document collection: two parents,
     * the second reachable from the working branch, or the one parent of a version commit onto an absent {@code main},
     * reachable from the working branch and with the same tree. For a numbered collection: at most one parent, every
     * changed path belonging to the entry ({@link DocumentPaths#belongs}).
     */
    private static boolean versionShaped(Repository repository, RevCommit commit, DocumentKey key, ObjectId source)
            throws IOException {
        int parents = commit.getParentCount();
        if (key.collection().kind() == DocumentCollection.Kind.NUMBERED) {
            return parents <= 1 && onlyEntryChanged(repository,
                    parents == 0 ? null : commitTree(repository, commit.getParent(0)), commit.getTree(), key);
        }
        if (parents == 2) {
            return reachable(repository, commit.getParent(1), source);
        }
        return parents == 1 && commitTree(repository, commit.getParent(0)).equals(commit.getTree())
                && reachable(repository, commit.getParent(0), source);
    }

    /**
     * Whether the state a finalize asks for is the newest version of the document already, so the finalize returns
     * that version and writes none: the version commit has the shape a finalize writes ({@link #versionShaped}) and
     * holds the state. The state is the pinned commit, or without a pin the fetched tip of the branch. For a
     * per-document collection the version holds it when it merged that very commit. For a numbered collection, whose
     * version commit has only {@code main} as its parent, the version holds it when every path of the entry is the
     * same in both and no commit from the source commit the version names ({@link #namedSource}) to the state
     * changed one, so an entry that was changed and changed back is a new state; a save of another entry of the
     * collection changes none.
     *
     * @param version the commit of the newest version, a version commit on {@code main} ({@link VersionTags})
     * @param source  the fetched tip of the working or collection branch
     */
    private static boolean isNewestVersion(Repository repository, ObjectId version, Request request, ObjectId source)
            throws IOException {
        DocumentKey key = request.key();
        @Nullable ObjectId pinned = request.pinned();
        ObjectId state = pinned == null ? source : pinned;
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            RevCommit commit = RepositoryReader.parseCommit(walk, version);
            if (!versionShaped(repository, commit, key, source)) {
                return false;
            }
            if (key.collection().kind() != DocumentCollection.Kind.NUMBERED) {
                return !movedOn(repository, version, key, state);
            }
            walk.parseBody(commit);
            @Nullable ObjectId named = namedSource(repository, commit);
            return named != null && heldCommitTree(repository, state) != null
                    && entryKept(repository, commit.getTree(), key, named, state);
        }
    }

    /**
     * The source commit a version commit names in its trailer {@value IdentityTrailers#SOURCE_COMMIT}, which the store
     * writes last ({@link #metadata}); {@code null} when the commit names none, several or a text that is no full
     * commit id, or one the clone does not hold as a commit. The commit is a version commit on {@code main} already,
     * so its trailer is the store's own; it decides nothing about whether a commit is a version.
     */
    private static @Nullable ObjectId namedSource(Repository repository, RevCommit version) throws IOException {
        List<String> named = RepositoryReader.read(version, "commit",
                () -> version.getFooterLines(IdentityTrailers.SOURCE_COMMIT).stream().distinct().toList());
        if (named.size() != 1 || !FULL_COMMIT_ID.matcher(named.getFirst()).matches()) {
            return null;
        }
        ObjectId source = ObjectId.fromString(named.getFirst());
        return heldCommitTree(repository, source) == null ? null : source;
    }

    /**
     * Whether every commit on the first-parent chain from a state back to the source commit of a version holds the
     * paths of the entry as the version does. A chain that does not reach the source commit proves nothing. The
     * state is compared with the version, and every commit behind it with its child.
     */
    private static boolean entryKept(Repository repository, ObjectId versionTree, DocumentKey key, ObjectId source,
            ObjectId state) throws IOException {
        if (!reachable(repository, source, state)) {
            return false;
        }
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            RevCommit commit = RepositoryReader.parseCommit(walk, state);
            if (!onlyEntryUnchanged(repository, versionTree, commit.getTree(), key)) {
                return false;
            }
            // each further commit is compared with its child, a small difference, and so holds the entry as well
            while (!commit.equals(source)) {
                if (commit.getParentCount() == 0) {
                    return false;
                }
                RevCommit parent = RepositoryReader.parseCommit(walk, commit.getParent(0));
                if (!onlyEntryUnchanged(repository, parent.getTree(), commit.getTree(), key)) {
                    return false;
                }
                commit = parent;
            }
            return true;
        }
    }

    /**
     * Whether a commit, the fetched tip of the working or collection branch or, for a pinned finalize, the pinned
     * commit, is newer than a merged version whose reference is missing: for a per-document collection, it is not the
     * parent the version commit merged (or, onto an absent {@code main}, its only parent); for a numbered collection, a
     * path of the entry differs between the version commit and it. A pinned commit the clone does not hold as a commit
     * (an id it never fetched, or one that names a tree or a blob) cannot be what the version merged, so it is newer in
     * both kinds of collection and reading it fails nothing.
     */
    private static boolean movedOn(Repository repository, ObjectId version, DocumentKey key, ObjectId source)
            throws IOException {
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            RevCommit commit = RepositoryReader.parseCommit(walk, version);
            if (key.collection().kind() == DocumentCollection.Kind.NUMBERED) {
                @Nullable ObjectId sourceTree = heldCommitTree(repository, source);
                return sourceTree == null || !onlyEntryUnchanged(repository, commit.getTree(), sourceTree, key);
            }
            RevCommit merged = commit.getParent(commit.getParentCount() == 2 ? 1 : 0);
            return !merged.equals(source);
        }
    }

    /**
     * The tree of a commit, or {@code null} when the clone does not hold the object or it is no commit. Only a commit id
     * the caller passed in can be one of those: the tips this class reads come from the clone itself.
     */
    private static @Nullable ObjectId heldCommitTree(Repository repository, AnyObjectId commit) throws IOException {
        try {
            return commitTree(repository, commit);
        } catch (MissingObjectException | IncorrectObjectTypeException e) {
            LOGGER.debug("The pinned commit of a finalize is not a commit of the clone: %s",
                    e.getClass().getSimpleName());
            return null;
        }
    }

    /** Whether no path of the entry differs between two trees. */
    private static boolean onlyEntryUnchanged(Repository repository, ObjectId one, ObjectId other, DocumentKey key)
            throws IOException {
        return RepositoryReader.read(other, TREE, () -> {
            try (TreeWalk walk = RepositoryReader.treeWalk(repository)) {
                walk.addTree(one);
                walk.addTree(other);
                walk.setRecursive(true);
                walk.setFilter(TreeFilter.ANY_DIFF);
                while (walk.next()) {
                    if (DocumentPaths.belongs(key, walk.getPathString())) {
                        return false;
                    }
                }
            }
            return true;
        });
    }

    /** Whether the commit is the tip or an ancestor of it. */
    private static boolean reachable(Repository repository, AnyObjectId commit, ObjectId tip) throws IOException {
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            return RepositoryReader.isMergedInto(walk, RepositoryReader.parseCommit(walk, commit),
                    RepositoryReader.parseCommit(walk, tip));
        }
    }

    /**
     * Whether every path that changed from one tree to the other belongs to the entry. A finalize of an unchanged
     * entry changes no path; a save, which writes no commit without changes, always changes one.
     */
    private static boolean onlyEntryChanged(Repository repository, @Nullable ObjectId from, ObjectId to,
            DocumentKey key) throws IOException {
        return RepositoryReader.read(to, TREE, () -> {
            try (TreeWalk walk = RepositoryReader.treeWalk(repository)) {
                if (from == null) {
                    walk.addTree(new EmptyTreeIterator());
                } else {
                    walk.addTree(from);
                }
                walk.addTree(to);
                walk.setRecursive(true);
                walk.setFilter(TreeFilter.ANY_DIFF);
                while (walk.next()) {
                    if (!DocumentPaths.belongs(key, walk.getPathString())) {
                        return false;
                    }
                }
            }
            return true;
        });
    }

    /**
     * The versions of the document after the fetch: the next number and the object the latest version reference
     * points at, the version commit for the lightweight Git tags the store writes.
     */
    private static Versions versions(Repository repository, DocumentKey key) throws IOException {
        VersionTags tags = VersionTags.of(repository, key);
        VersionTags.@Nullable VersionTag latest = tags.latest();
        return new Versions(tags.nextNumber(), latest == null ? null : latest.commit(), latest);
    }

    /** The message of a version commit, composed by the store. */
    private static String message(DocumentKey key, int number) {
        return subjectPrefix(key) + number;
    }

    /** The subject of a version commit of the document before its number: {@code Finalize <collection>/<id> v}. */
    private static String subjectPrefix(DocumentKey key) {
        return "Finalize " + key.collection().name() + "/" + key.id() + " v";
    }

    /**
     * Writes the local version reference by an update that expects it absent, without a reflog; whether it was
     * created.
     */
    private boolean createReference(Repository repository, String reference, ObjectId commit) throws IOException {
        RefUpdate update = repository.updateRef(reference);
        update.setExpectedOldObjectId(ObjectId.zeroId());
        update.setNewObjectId(commit);
        update.disableRefLog();
        RefUpdate.Result result = RepositoryReader.update(repository, update);
        if (result != RefUpdate.Result.NEW) {
            LOGGER.debug("A local version reference in %s was not created: %s", clone.alias(), result);
            return false;
        }
        return true;
    }

    /**
     * Deletes the local version reference of a finalize whose push of {@code main} failed, expecting it at the version
     * commit, without a reflog. A failed delete changes nothing the remote holds; the next fetch prunes the reference
     * the remote lacks.
     */
    private void deleteReference(Repository repository, String reference, ObjectId commit) {
        try {
            RefUpdate update = repository.updateRef(reference);
            update.setExpectedOldObjectId(commit);
            update.setForceUpdate(true);
            update.disableRefLog();
            RefUpdate.Result result = RepositoryReader.delete(repository, update);
            if (result != RefUpdate.Result.FORCED) {
                LOGGER.debug("A local version reference in %s was not deleted: %s", clone.alias(), result);
            }
        } catch (IOException e) {
            LOGGER.debug("A local version reference in %s was not deleted: %s", clone.alias(),
                    e.getClass().getName());
        }
    }

    /**
     * Moves the local {@code main} to the accepted version commit, expecting the fetched tip, without a reflog. A failed
     * move changes nothing the remote holds; the next fetch mirrors the remote {@code main} into the clone.
     */
    private static void moveMain(Repository repository, ObjectId expected, ObjectId commit) {
        try {
            RefUpdate update = repository.updateRef(StoreReferences.MAIN);
            update.setExpectedOldObjectId(expected);
            update.setNewObjectId(commit);
            update.disableRefLog();
            RefUpdate.Result result = RepositoryReader.update(repository, update);
            if (result != RefUpdate.Result.NEW && result != RefUpdate.Result.FAST_FORWARD) {
                LOGGER.debug("The local main was not moved after the accepted version commit: %s", result);
            }
        } catch (IOException e) {
            LOGGER.debug("The local main was not moved after the accepted version commit: %s",
                    e.getClass().getName());
        }
    }

    private static @Nullable ObjectId tip(Repository repository, String ref) throws IOException {
        @Nullable Ref found = RepositoryReader.reference(repository, ref).orElse(null);
        return found == null ? null : found.getObjectId();
    }

    private static ObjectId commitTree(Repository repository, AnyObjectId commit) throws IOException {
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            return RepositoryReader.parseCommit(walk, commit).getTree().copy();
        }
    }

    /**
     * Logs the result of a finalize and returns it; an {@link StoreOutcome#INCOMPLETE} finalize was logged where its
     * reference and commit are known.
     */
    private StoreResult<Version> report(String source, StoreResult<Version> result) {
        if (result.isOk()) {
            Version version = Objects.requireNonNull(result.value());
            LOGGER.info(GitStoreLogMessages.INFO.FINALIZED, clone.alias(), version.reference(), version.commitId());
        } else if (result.outcome() != StoreOutcome.INCOMPLETE) {
            LOGGER.warn(GitStoreLogMessages.WARN.FINALIZE_NOT_COMPLETED, clone.alias(), source,
                    StoreResult.name(result.outcome()));
        }
        return result;
    }

    private static <V> StoreResult<V> passedOn(GitOutcome outcome, String detail) {
        return new StoreResult<>(new StoreResult.PassedOn(outcome), null, detail);
    }

    /**
     * The input of a finalize.
     *
     * @param author   the author of the version commit
     * @param identity the checked trailers of the caller's attestation and whether it was marked as verified
     * @param key      the document or entry
     * @param source   the working or collection branch
     * @param pinned   the commit the branch must point to on every attempt that writes a version commit, the merge
     *                 input of the finalize; {@code null} for a finalize of the tip as each attempt finds it
     * @param updates  the references the finalize moved, in the clone by its fetches and on the remote by its pushes,
     *                 collected on the finalizing thread and emitted after the locks were released
     * @param receipt  the receipt of the caller, filled on the finalizing thread before the emission
     */
    private record Request(Author author, IdentityTrailers.Checked identity, DocumentKey key, String source,
    @Nullable ObjectId pinned, List<StoreEvents.Update> updates, SaveReceipt receipt) {
    }

    /**
     * What one attempt read after its fetch.
     *
     * @param main      the fetched tip of {@code main}; {@code null} when {@code main} is absent
     * @param source    the tip of the working or collection branch
     * @param previous  the commit of the previous version; {@code null} for the first version
     * @param number    the number of this version
     * @param reference the full name of its reference
     * @param message   the store-composed subject of the version commit
     */
    private record Attempt(@Nullable ObjectId main, ObjectId source, @Nullable ObjectId previous, int number,
    String reference, String message) {
    }

    /**
     * One path a finalize changes.
     *
     * @param path the repository-relative path
     * @param blob the blob the path is set to; {@code null} for a delete
     * @param mode the raw mode of the path in the source tree
     */
    private record Change(String path, @Nullable ObjectId blob, int mode) {
    }

    /**
     * The tree entry of a path.
     *
     * @param mode the raw mode
     * @param id   the object id
     */
    private record Entry(int mode, ObjectId id) {
    }

    /**
     * The versions of a document as the attempt found them.
     *
     * @param next     the number of this version
     * @param previous the commit of the latest version; {@code null} for the first version
     * @param latest   the latest version; {@code null} for the first version
     */
    private record Versions(long next, @Nullable ObjectId previous, VersionTags.@Nullable VersionTag latest) {
    }
}
