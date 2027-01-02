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
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.BlobStreams;
import de.cuioss.git.document.core.GitIdentity;
import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RepositoryReader;
import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * The writes of one opened clone ({@link StoreClone}): the drafts, their listing, the explicit save, the finalizing
 * and the draft expiry, over {@link DraftReferences}, {@link ExplicitSave}, {@link DocumentFinalization} and
 * {@link DraftExpiry}. A successful save and a complete or incomplete finalize hand one due check of the anchoring to
 * the schedules of the clone ({@link CloneSchedules#triggerDueCheck()}) once every lock of the operation was released.
 * The locks and their order are those {@link StoreWriter} documents; this class adds none.
 */
final class CloneWrites {

    /** The detail of an {@code at} of {@code open} that is no commit id, target branch or version of the document. */
    static final String OPEN_AT = "at: not a commit, the target branch or a version of the document";

    /** The detail of an {@code open} whose commit, version or file does not exist. */
    static final String OPEN_NOT_FOUND = "open: no such file";

    /** The detail of an {@code open} of a path that belongs to no file of the document. */
    static final String OPEN_PATH = "path: not a file of the document";

    /** The name of the author argument, for its null check. */
    private static final String AUTHOR_ARGUMENT = "author";

    private static final String RECEIPT_ARGUMENT = "receipt";

    private final ExplicitSave.Clone clone;
    private final Parts parts;
    private final Runnable dueCheck;
    private final List<String> requiredTrailers;

    /**
     * The parts that write to the clone.
     *
     * @param drafts        the drafts
     * @param saves         the explicit save
     * @param finalizations the finalizing
     * @param expiry        the draft expiry
     * @param uploads       the uploads
     */
    record Parts(DraftReferences drafts, ExplicitSave saves, DocumentFinalization finalizations, DraftExpiry expiry,
    Uploads uploads) {

        /**
         * Checks the parts.
         *
         * @param drafts        the drafts
         * @param saves         the explicit save
         * @param finalizations the finalizing
         * @param expiry        the draft expiry
         * @param uploads       the uploads
         * @throws NullPointerException if a part is {@code null}
         */
        Parts {
            Objects.requireNonNull(drafts, "drafts");
            Objects.requireNonNull(saves, "saves");
            Objects.requireNonNull(finalizations, "finalizations");
            Objects.requireNonNull(expiry, "expiry");
            Objects.requireNonNull(uploads, "uploads");
        }
    }

    /**
     * Creates the writes of a clone.
     *
     * @param clone    the opened bare clone with its maintenance and transport locks
     * @param parts    the parts that write to the clone
     * @param dueCheck         hands one due check of the anchoring to the registered schedule, after the locks were
     *                         released
     * @param requiredTrailers the keys every save and version commit must carry ({@code commit.required-trailers})
     * @throws NullPointerException if an argument or a required key is {@code null}
     */
    CloneWrites(ExplicitSave.Clone clone, Parts parts, Runnable dueCheck, List<String> requiredTrailers) {
        this.clone = Objects.requireNonNull(clone, "clone");
        this.parts = Objects.requireNonNull(parts, "parts");
        this.dueCheck = Objects.requireNonNull(dueCheck, "dueCheck");
        this.requiredTrailers = List.copyOf(Objects.requireNonNull(requiredTrailers, "requiredTrailers"));
    }

    /**
     * Writes a draft of the author the writer resolved through the directory under the shared side of the maintenance
     * lock; see {@link Binaries#draft(Caller, DocumentKey, List, Map, String)}. A put by blob id among the edits is
     * {@link StoreOutcome#MALFORMED} ({@value Uploads#RAW_BLOB}); the binaries become puts by the ids of their uploads
     * after the issuer check ({@link Uploads#resolve}), and once the draft commit is written their upload references
     * are deleted ({@link Uploads#delete}). Nothing is written for a refused edit or binary. With {@code onlyNew}, the
     * draft is written only where the author holds none ({@link Binaries#newDraft(Caller, DocumentKey, List, Map,
     * String)}); otherwise it is written only onto the blobs the content expects
     * ({@link Binaries#draft(Caller, DocumentKey, List, Map, Map, String)}).
     */
    StoreResult<String> draft(Author author, DocumentKey key, DraftContent content, String message, boolean onlyNew) {
        List<GitTreeEdit> copy = content.edits();
        Map<String, BinaryRef> handles = content.binaries();
        if (Uploads.holdsRawBlob(copy)) {
            return StoreResult.of(StoreOutcome.MALFORMED, Uploads.RAW_BLOB);
        }
        return clone.guard().shared(() -> {
            try (var claims = parts.uploads().claims()) {
                var resolved = parts.uploads().resolve(handles, claims);
                if (!resolved.isOk()) {
                    return new StoreResult<String>(resolved.outcome(), null, resolved.detail());
                }
                Uploads.Resolved puts = Objects.requireNonNull(resolved.value());
                List<GitTreeEdit> all = new ArrayList<>(copy);
                all.addAll(puts.puts());
                StoreResult<String> written = onlyNew ? parts.drafts().writeNew(author, key, all, message)
                        : parts.drafts().write(author, key, all, content.expected(), message);
                if (written.isOk()) {
                    parts.uploads().delete(puts.consumed());
                }
                return written;
            }
        });
    }

    /**
     * Writes the draft commit that takes back changes of the draft of the author the writer resolved through the
     * directory, under the shared side of the maintenance lock and then the lock of the draft, so no save of the draft
     * writes or deletes a record meanwhile; see {@link StoreWriter#restoreDraft} and {@link DraftReferences#restore}.
     * A put by blob id among the edits is {@link StoreOutcome#MALFORMED} ({@value Uploads#RAW_BLOB}).
     */
    StoreResult<String> restore(Author author, DocumentKey key, List<GitTreeEdit> edits,
            DraftReferences.Restored restored, String message) {
        Objects.requireNonNull(author, AUTHOR_ARGUMENT);
        Objects.requireNonNull(key, "key");
        if (Uploads.holdsRawBlob(edits)) {
            return StoreResult.of(StoreOutcome.MALFORMED, Uploads.RAW_BLOB);
        }
        var draftRef = StoreReferences.draft(author.pseudonym(), key);
        if (!draftRef.isOk()) {
            return draftRef;
        }
        String refName = Objects.requireNonNull(draftRef.value());
        return clone.guard().shared(() -> clone.guard().draft(refName,
                () -> parts.drafts().restore(author, key, edits, restored, message)));
    }

    /**
     * Discards the draft of the author the writer resolved through the directory, under the shared side of the
     * maintenance lock and then the lock of the draft, so it waits for a save of the draft that runs and no save of it
     * starts meanwhile; see {@link StoreWriter#discardDraft}. A {@code CONFLICT} keeps the draft when a draft write
     * moved it, and comes after the draft is deleted when its applied-draft reference cannot be deleted, a case
     * {@link DraftReferences#discard} shows to be safe.
     */
    StoreResult<Void> discard(Author author, DocumentKey key) {
        Objects.requireNonNull(author, AUTHOR_ARGUMENT);
        Objects.requireNonNull(key, "key");
        var draftRef = StoreReferences.draft(author.pseudonym(), key);
        if (!draftRef.isOk()) {
            return new StoreResult<>(draftRef.outcome(), null, draftRef.detail());
        }
        String refName = Objects.requireNonNull(draftRef.value());
        return clone.guard().shared(() -> clone.guard().draft(refName, () -> parts.drafts().discard(refName)));
    }

    /**
     * Uploads content of a declared length under the shared side of the maintenance lock, bounded by the configured
     * limit lowered by the caller's and streamed through the check; see
     * {@link Binaries#upload(InputStream, long, long, BinaryCheck)}.
     */
    StoreResult<BinaryRef> upload(InputStream content, long length, long lowerLimit, BinaryCheck check) {
        return parts.uploads().upload(content, length, lowerLimit, check);
    }

    /**
     * Uploads content of a declared length changed by a transform; see
     * {@link Binaries#upload(InputStream, long, long, BinaryCheck, BinaryCheck.Transform)}.
     */
    StoreResult<BinaryRef> upload(InputStream content, long length, long lowerLimit, BinaryCheck check,
            BinaryCheck.Transform transform) {
        return parts.uploads().upload(content, length, lowerLimit, check, transform);
    }

    /**
     * Opens the content of a file of a document at the tip of its target branch, a commit or one of its versions, under
     * the shared side of the maintenance lock, which is released when this call returns; see {@link Binaries#open}.
     * The reader the content is opened on is handed to the content, which closes it; on every other path it is closed
     * here. A commit id is not checked. The content takes the clone, the guard and the limit along, so it can reopen its blob after a repack.
     */
    StoreResult<BinaryContent> open(DocumentKey key, String path, String at) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(at, "at");
        if (!DocumentPaths.belongs(key, path)) {
            return StoreResult.of(StoreOutcome.MALFORMED, OPEN_PATH);
        }
        return clone.guard().shared(() -> {
            Repository repository = clone.repository();
            ObjectReader reader = repository.newObjectReader();
            boolean handedOver = false;
            // a walk on the caller's reader leaves the reader open when it closes (JGit 8.0.0 RevWalk(ObjectReader))
            try (RevWalk walk = RepositoryReader.walk(reader)) {
                var start = start(repository, key, at);
                if (!start.isOk()) {
                    return new StoreResult<BinaryContent>(start.outcome(), null, start.detail());
                }
                RevCommit commit = RepositoryReader.parseCommit(walk, Objects.requireNonNull(start.value()));
                Optional<RepositoryReader.PathEntry> entry = RepositoryReader.findEntry(reader, path, commit.getTree());
                if (entry.isEmpty() || !isFile(entry.get().rawMode())) {
                    return notFound();
                }
                long limit = parts.uploads().limit();
                GitResult<BlobStreams.OpenBlob> opened = new BlobStreams().open(reader, entry.get().objectId(), limit);
                if (!opened.isOk()) {
                    return StoreResult.<BinaryContent>passOn(opened);
                }
                handedOver = true;
                return StoreResult.ok(new BinaryContent(repository, clone.guard(), limit, reader,
                        Objects.requireNonNull(opened.value())));
            } catch (MissingObjectException | IncorrectObjectTypeException _) {
                return notFound();
            } catch (IOException e) {
                return StoreResult.<BinaryContent>passOn(GitResult.of(GitOutcome.FAILED,
                        "open: " + e.getClass().getSimpleName()));
            } finally {
                if (!handedOver) {
                    reader.close();
                }
            }
        });
    }

    /** Whether a raw mode is that of a file: a regular or an executable one. */
    private static boolean isFile(int rawMode) {
        return FileMode.REGULAR_FILE.equals(rawMode) || FileMode.EXECUTABLE_FILE.equals(rawMode);
    }

    private static <V> StoreResult<V> notFound() {
        return StoreResult.passOn(GitResult.of(GitOutcome.NOT_FOUND, OPEN_NOT_FOUND));
    }

    /**
     * The commit or version an {@code at} of {@link #open} names: a full commit id, the target branch of the document
     * ({@link StoreReferences#target(DocumentKey)}) for its tip, or a version reference of the document
     * ({@link StoreReferences#version(DocumentKey, int)}), matched whole by
     * {@link StoreReferences#versionNumber(DocumentKey, String)} and answered with its version commit only when it is
     * a version ({@link VersionTags}). Anything else is {@link StoreOutcome#MALFORMED}
     * before a reference is read, a name below the versions with another last segment, a further segment or a
     * {@code ..} segment included: JGit 8.0.0 {@code RefDirectory} resolves a loose reference as a file below the git
     * directory without refusing {@code ..}, so such a name could reach another reference.
     */
    private static StoreResult<ObjectId> start(Repository repository, DocumentKey key, String at) throws IOException {
        if (GitIdentity.isFullCommitId(at)) {
            return StoreResult.ok(ObjectId.fromString(at));
        }
        if (!at.equals(StoreReferences.target(key))) {
            if (StoreReferences.versionNumber(key, at).isEmpty()) {
                return StoreResult.of(StoreOutcome.MALFORMED, OPEN_AT);
            }
            // a tag of that name that is no version names no version to open
            return VersionTags.of(repository, key).versions().stream()
                    .filter(version -> version.reference().equals(at)).findFirst()
                    .map(version -> StoreResult.ok(version.commit())).orElseGet(CloneWrites::notFound);
        }
        @Nullable Ref ref = RepositoryReader.reference(repository, at).orElse(null);
        @Nullable ObjectId id = ref == null ? null : ref.getObjectId();
        return id == null ? notFound() : StoreResult.ok(id);
    }

    /** Checks an attestation as {@link #save} checks it; see {@link StoreWriter#checkAttestation}. */
    StoreResult<Void> checkAttestation(Attestation attestation) {
        var checked = IdentityTrailers.read(attestation, requiredTrailers);
        return checked.isOk() ? new StoreResult<>(StoreOutcome.OK, null, null)
                : new StoreResult<>(checked.outcome(), null, checked.detail());
    }

    /** The detail of a draft search on a writer that was closed. */
    static final String DRAFTS_CLOSED = "drafts: the writer is closed";

    /**
     * Searches the drafts of a user under the shared side of the maintenance lock; see
     * {@link StoreWriter#draftFinder()}. A closed writer no longer answers for its clone, so its search is
     * {@link StoreOutcome#UNAVAILABLE} without a read.
     */
    StoreResult<List<Draft>> findDrafts(DraftQuery query) {
        Objects.requireNonNull(query, "query");
        if (clone.closed().get()) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, DRAFTS_CLOSED);
        }
        return clone.guard().shared(() -> parts.drafts().list(query.pseudonym()));
    }

    /**
     * Saves a draft of the author the writer resolved through the directory; see
     * {@link StoreWriter#save(Caller, Attestation, DocumentKey, Map, String, SaveStep, SaveReceipt)}. The trailers of
     * the attestation are read once and checked ({@link IdentityTrailers#read}) before anything is read from or written
     * to the clone; every attempt of the save writes that checked snapshot. The receipt is passed to the save, which
     * fills it before its events are emitted.
     */
    SaveResult save(Author author, Attestation attestation, DocumentKey key, Map<String, String> expectedBlobIds,
            String message, @Nullable SaveStep step, SaveReceipt receipt) {
        Objects.requireNonNull(author, AUTHOR_ARGUMENT);
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(expectedBlobIds, "expectedBlobIds");
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(receipt, RECEIPT_ARGUMENT);
        var checked = IdentityTrailers.read(attestation, requiredTrailers);
        if (!checked.isOk()) {
            return SaveResult.NotSaved.of(checked);
        }
        SaveResult result = parts.saves().save(author, new SaveMessage(Objects.requireNonNull(checked.value()), message),
                key, expectedBlobIds, step, receipt);
        if (result instanceof SaveResult.Saved) {
            dueCheck.run();
        }
        return result;
    }

    /**
     * Saves from the step alone as the author the writer resolved through the directory; see
     * {@link StoreWriter#saveFromStep(Caller, Attestation, DocumentKey, String, SaveStep, SaveReceipt)}. The trailers
     * of the attestation are read once and checked before anything is read from or written to the clone.
     */
    SaveResult saveFromStep(Author author, Attestation attestation, DocumentKey key, String message, SaveStep step,
            SaveReceipt receipt) {
        Objects.requireNonNull(author, AUTHOR_ARGUMENT);
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(step, "step");
        Objects.requireNonNull(receipt, RECEIPT_ARGUMENT);
        var checked = IdentityTrailers.read(attestation, requiredTrailers);
        if (!checked.isOk()) {
            return SaveResult.NotSaved.of(checked);
        }
        SaveResult result = parts.saves().saveFromStep(author,
                new SaveMessage(Objects.requireNonNull(checked.value()), message), key, step, receipt);
        if (result instanceof SaveResult.Saved) {
            dueCheck.run();
        }
        return result;
    }

    /**
     * Finalizes a document or entry into its next version, pinned to a commit or not, as the author the writer
     * resolved through the directory; see {@link StoreWriter#finalizeVersion(Caller, Attestation, DocumentKey, String)}
     * and {@link StoreWriter#finalizeVersion(Caller, Attestation, DocumentKey)}. The trailers of the attestation are read
     * once and checked before anything is read from or written to the clone; every attempt writes that checked
     * snapshot. The receipt is passed to the finalize, which fills it before its events are emitted.
     */
    StoreResult<Version> finalizeVersion(Author author, Attestation attestation, DocumentKey key,
            @Nullable String expectedCommitId, SaveReceipt receipt) {
        Objects.requireNonNull(author, AUTHOR_ARGUMENT);
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(receipt, RECEIPT_ARGUMENT);
        if (clone.guard().insideCallback()) {
            // a finalize nested in a save step or an anchor provider call: refused as a nested save is
            return StoreResult.of(StoreOutcome.REFUSED, ExplicitSave.IN_CALLBACK);
        }
        var checked = IdentityTrailers.read(attestation, requiredTrailers);
        if (!checked.isOk()) {
            return new StoreResult<>(checked.outcome(), null, checked.detail());
        }
        var result = parts.finalizations().finalizeVersion(author, Objects.requireNonNull(checked.value()), key,
                expectedCommitId, receipt);
        if (result.isOk() || result.outcome() == StoreOutcome.INCOMPLETE) {
            dueCheck.run();
        }
        return result;
    }

    /** The draft expiry of the clone; see {@link StoreWriter#expireDrafts}. */
    DraftExpiry expiry() {
        return parts.expiry();
    }

    /**
     * What a draft write puts and what it expects.
     *
     * @param edits    the edits
     * @param binaries the upload per path
     * @param expected the blob id the caller read per path, the zero id for a path read as absent; empty to expect
     *                 nothing
     */
    record DraftContent(List<GitTreeEdit> edits, Map<String, BinaryRef> binaries, Map<String, ObjectId> expected) {

        /**
         * Copies the three collections.
         *
         * @throws NullPointerException if an argument or an element is {@code null}
         */
        DraftContent {
            edits = List.copyOf(Objects.requireNonNull(edits, "edits"));
            binaries = Map.copyOf(Objects.requireNonNull(binaries, "binaries"));
            expected = Map.copyOf(Objects.requireNonNull(expected, "expected"));
        }
    }
}
