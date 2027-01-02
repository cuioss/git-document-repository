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

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.core.GitTreeEdit;

/**
 * The binary content of one {@link StoreWriter} (GDR-STORE-27): the upload of content of a declared length into the
 * clone, which returns the {@link BinaryRef} a draft with binaries ({@link #draft}, {@link #newDraft}) or a save step
 * consumes, and the open of the content of a file of a document as a stream. The writer returns the one instance it
 * holds ({@link StoreWriter#binaries()}); it works on the writer's clone, under the writer's locks, and keeps no state
 * of its own. Every call ends as the writer's calls do: an
 * expected non-success is a {@link StoreResult}, and the writer's {@link StoreWriter#close()} releases the clone it
 * works on.
 *
 * @since 0.1
 */
public final class Binaries {

    /**
     * The detail of the conflict of a draft write that expects blob ids
     * ({@link #draft(Caller, DocumentKey, List, Map, Map, String)}): a file changed since the caller read it.
     */
    public static final String CHANGED_SINCE_READ = "expectedBlobIds: a file changed since it was read";

    /** The detail of an expected path that is no path of a repository. */
    public static final String INVALID_EXPECTED_PATH = "expectedBlobIds: not a path of a repository";

    /**
     * The opened clone of the writer with the parts that work on it: its writes run every upload and open, its writes
     * that name an author every draft with binaries, and the writer reaches the clone through this instance.
     */
    private final StoreClone clone;

    /**
     * Creates the binary content of a writer over its opened clone; only {@link CloneOpening#writer} calls it, once per
     * writer.
     *
     * @param clone the opened clone of the writer
     * @throws NullPointerException if {@code clone} is {@code null}
     */
    Binaries(StoreClone clone) {
        this.clone = Objects.requireNonNull(clone, "clone");
    }

    /**
     * Writes an intermediate save with binaries: {@link StoreWriter#draft(Caller, DocumentKey, List, String)}, with each
     * upload of this writer ({@link #upload}) put at its path as a regular file that references the uploaded blob by
     * its id, so the content of a blob stored whole is never read into memory (GDR-STORE-27). Once the draft commit is
     * written, the upload references of the binaries are deleted: the draft keeps their blobs, and a handle cannot be
     * used again.
     *
     * @param caller   the caller, whose pseudonym names the draft reference and the commit's author
     * @param key      the document or entry
     * @param edits    the edits, applied onto the draft's current tree
     * @param binaries the upload per path, possibly none; a path both name is refused by the commit writer
     * @param message  the commit message
     * @return the results of {@link StoreWriter#draft(Caller, DocumentKey, List, String)}, a binary that would drop a
     *         file the edits do not delete refused as a put is, and
     *         {@link StoreOutcome#MALFORMED} with nothing written for a handle another writer issued (detail
     *         {@code binaries: not an upload of this writer}), one another running draft or save holds (detail
     *         {@code binaries: the upload is used by another call}) or one whose upload a draft or save consumed or the
     *         expiry deleted (detail {@code binaries: the upload was consumed})
     * @throws NullPointerException if an argument, a path or a handle is {@code null}; an exception of the directory
     *                              propagates unchanged
     */
    public StoreResult<String> draft(Caller caller, DocumentKey key, List<GitTreeEdit> edits,
            Map<String, BinaryRef> binaries, String message) {
        return clone.authored().draft(caller, key, edits, binaries, message);
    }

    /**
     * Writes an intermediate save with binaries only onto the files the caller read:
     * {@link #draft(Caller, DocumentKey, List, Map, String)}, refused when a path of {@code expectedBlobIds} holds
     * another blob in the commit the write would follow, which is the tip of the draft or, for the first write of a
     * draft, the tip of the local target branch, else of {@code main}, or no commit for a per-key collection without
     * its branch, which starts empty. The comparison and the write are one
     * compare-and-swap of the draft reference, so a draft write that lands between the caller's read and this write
     * is never replaced unread: this write ends as a conflict, with nothing written and every upload kept for the
     * next call. A caller that rewrites a whole file from what it read, as a change of one key of a document's data
     * file, passes the blob id it read and reads again on the conflict.
     *
     * @param caller          the caller, whose pseudonym names the draft reference and the commit's author
     * @param key             the document or entry
     * @param edits           the edits, applied onto the draft's current tree
     * @param binaries        the upload per path, possibly none
     * @param expectedBlobIds the full blob id the caller read per repository-relative path; the zero id expects the
     *                        path absent; empty to expect nothing
     * @param message         the commit message
     * @return the results of {@link #draft(Caller, DocumentKey, List, Map, String)};
     *         {@link StoreOutcome#MALFORMED} with nothing written for an expected blob id that is no full object id
     *         (detail {@code expectedBlobIds: not a full object id}, never the value) or an expected path that is no
     *         path of a repository (detail {@value #INVALID_EXPECTED_PATH}); and the passed-on
     *         {@link de.cuioss.git.document.core.GitOutcome#CONFLICT} with the detail {@value #CHANGED_SINCE_READ}
     *         when an expected path holds another blob, or none
     * @throws NullPointerException if an argument, a path, a handle or an expected blob id is {@code null}; an
     *                              exception of the directory propagates unchanged
     */
    public StoreResult<String> draft(Caller caller, DocumentKey key, List<GitTreeEdit> edits,
            Map<String, BinaryRef> binaries, Map<String, String> expectedBlobIds, String message) {
        return clone.authored().draft(caller, key, edits, binaries, expectedBlobIds, message);
    }

    /**
     * Writes the first intermediate save of a document with binaries:
     * {@link StoreWriter#newDraft(Caller, DocumentKey, List, String)}, with the binaries put and their upload
     * references deleted as by {@link #draft(Caller, DocumentKey, List, Map, String)}.
     *
     * @param caller   the caller, whose pseudonym names the draft reference and the commit's author
     * @param key      the document or entry
     * @param edits    the edits, applied onto the tip of the local target branch, else of {@code main}, or onto nothing
     *                 for a per-key collection without its branch
     * @param binaries the upload per path, possibly none
     * @param message  the commit message
     * @return the results of {@link #draft(Caller, DocumentKey, List, Map, String)}, or the passed-on
     *         {@link de.cuioss.git.document.core.GitOutcome#CONFLICT} when the caller holds a draft of the document
     * @throws NullPointerException if an argument, a path or a handle is {@code null}; an exception of the directory
     *                              propagates unchanged
     */
    public StoreResult<String> newDraft(Caller caller, DocumentKey key, List<GitTreeEdit> edits,
            Map<String, BinaryRef> binaries, String message) {
        return clone.authored().newDraft(caller, key, edits, binaries, message);
    }

    /**
     * Returns the opened clone of the writer with its repository, its notification seam and the parts that work on
     * it, for the writer and the index over it. The accessor is not named {@code clone()}, which would override
     * {@link Object#clone()} with weaker access.
     *
     * @return the clone
     */
    StoreClone storeClone() {
        return clone;
    }

    /**
     * Uploads binary content of a declared length into the clone, streamed from the caller and never held whole in
     * memory (GDR-STORE-27). The content is stored as one blob, packed whole by {@code git-core}
     * ({@link de.cuioss.git.document.core.BlobStreams}), and kept by a reference {@code refs/uploads/<ulid>} of the
     * clone, which is never pushed, until a draft or save consumes the returned handle. When the clone holds the same
     * bytes already, in a draft or a commit, the upload returns that blob and writes no second copy. An upload no draft
     * or save consumes loses its reference to {@link StoreWriter#expireDrafts} once its time lies at or before the
     * cutoff. The collection of the expiry is reachability-based: it removes the blob only when no other reference
     * reaches it. A stale reference another process holds locked is left, and the expiry reports its cleanup as
     * incomplete ({@link ExpiryReport.Undone#UPLOADS}), so the caller retries.
     * <p>
     * The upload runs under the shared side of the maintenance lock, like a draft, and holds it while it reads
     * {@code content}: until the stream ends, every {@link StoreWriter#expireDrafts} of the clone is a
     * {@link de.cuioss.git.document.core.GitOutcome#CONFLICT} and deletes nothing. The client that sends the content
     * so decides how long the expiry is kept away; an application bounds the time of a request body before it hands
     * the stream over, or receives the content first.
     *
     * @param content the content, read up to one byte past the declared length; the caller closes it
     * @param length  the length of the content in bytes, declared before it is read; at most
     *                {@code store.binaries.max-size} ({@link StoreConfiguration.Binaries}, default 16 MiB)
     * @return {@link StoreOutcome#OK} with the handle; the passed-on
     *         {@link de.cuioss.git.document.core.GitOutcome#REFUSED_BY_POLICY} for a negative length or one above the
     *         limit, refused before a byte is read, or a stream shorter or longer than declared, nothing referenced; the
     *         passed-on {@link de.cuioss.git.document.core.GitOutcome#FAILED} for an I/O failure, naming the class of
     *         the exception only
     * @throws NullPointerException     if {@code content} is {@code null}
     * @throws IllegalArgumentException if the writer's clock lies outside the range of a ULID
     */
    public StoreResult<BinaryRef> upload(InputStream content, long length) {
        return clone.writes().upload(content, length, Long.MAX_VALUE, BinaryCheck.none());
    }

    /**
     * Uploads binary content of a declared length for a use with a lower limit and a check, streamed as by
     * {@link #upload(InputStream, long)} (GDR-STORE-27).
     * <p>
     * The limit of the upload is {@code store.binaries.max-size} lowered by {@code limit}, the limit the caller sets for
     * a use, such as an attachment of a kind of document or an image; a larger {@code limit} leaves the configured one
     * as it is, so a use never raises it. The declared length is checked against
     * that limit before a byte is read. The check sees every piece of the content while it streams and decides once it
     * was stored ({@link BinaryCheck}); a refusal creates no upload reference. The next {@link StoreWriter#expireDrafts}
     * collects the stored blob only when no other reference reaches it, since an upload of bytes the clone holds
     * already returns the existing blob.
     *
     * @param content the content, read up to one byte past the declared length; the caller closes it
     * @param length  the length of the content in bytes, declared before it is read
     * @param limit   the limit of the use in bytes, which lowers {@code store.binaries.max-size} and never raises it
     * @param check   the check of the use; {@link BinaryCheck#none()} for none
     * @return the results of {@link #upload(InputStream, long)} against the lowered limit, and
     *         {@link StoreOutcome#MALFORMED} with the detail {@code content: refused by the check} for a content the
     *         check refused, nothing referenced
     * @throws NullPointerException     if {@code content} or {@code check} is {@code null}
     * @throws IllegalArgumentException if {@code limit} is negative or the writer's clock lies outside the range of a
     *                                  ULID; an exception of the check propagates unchanged, nothing referenced
     */
    public StoreResult<BinaryRef> upload(InputStream content, long length, long limit, BinaryCheck check) {
        return clone.writes().upload(content, length, limit, check);
    }

    /**
     * Uploads binary content of a declared length for a use that changes it, such as an image scaled down, with a
     * lower limit, a check and a transform (GDR-STORE-27). A transform works on the whole content in memory, so the
     * upload is bounded by {@link BinaryCheck#TRANSFORM_LIMIT_BYTES} (1 MiB) as well, for the content read and for the
     * content stored; a use whose binaries may be larger, such as an attachment, has no transform and uploads with
     * {@link #upload(InputStream, long, long, BinaryCheck)}.
     * <p>
     * The declared length is checked against the smallest of {@code store.binaries.max-size}, {@code limit} and the
     * transform bound before a byte is read. The content is then read, each piece handed to the check, which decides;
     * the transform changes the accepted content, and the transformed content is stored when it is within the same
     * bound. A refusal writes and references nothing.
     *
     * @param content   the content, read up to one byte past the declared length; the caller closes it
     * @param length    the length of the content in bytes, declared before it is read
     * @param limit     the limit of the use in bytes, which lowers {@code store.binaries.max-size} and never raises it
     * @param check     the check of the use, which sees the content as uploaded; {@link BinaryCheck#none()} for none
     * @param transform the transform of the use
     * @return {@link StoreOutcome#OK} with the handle of the transformed content; {@link StoreOutcome#MALFORMED} with
     *         the detail {@code content: refused by the check}; the passed-on
     *         {@link de.cuioss.git.document.core.GitOutcome#REFUSED_BY_POLICY} for a negative length
     *         ({@code length: negative}) or one above the bound ({@code length: larger than the limit}), a stream
     *         shorter or longer than declared ({@code stream: shorter than the declared length},
     *         {@code stream: longer than the declared length}) or a transformed content above the bound
     *         ({@code content: transformed larger than the limit}); the passed-on
     *         {@link de.cuioss.git.document.core.GitOutcome#FAILED} for an I/O failure, naming the class of the
     *         exception only
     * @throws NullPointerException     if an argument or the transformed content is {@code null}
     * @throws IllegalArgumentException if {@code limit} is negative or the writer's clock lies outside the range of a
     *                                  ULID; an exception of the check or the transform propagates unchanged, nothing
     *                                  written
     */
    public StoreResult<BinaryRef> upload(InputStream content, long length, long limit, BinaryCheck check,
            BinaryCheck.Transform transform) {
        return clone.writes().upload(content, length, limit, check, transform);
    }

    /**
     * Opens the content of a file of a document as a stream (GDR-STORE-27): at the tip of its target branch, at a
     * commit, or at one of its versions. The size of the blob is checked before it is opened, and a blob of at least
     * 64 KiB stored whole is read piece by piece; JGit 8.0.0 rebuilds a blob stored as a delta in memory. The caller
     * closes the returned content.
     * <p>
     * A commit id is not checked: the call takes no caller, so it cannot tell who may read the commit. It opens the file
     * at every commit the clone holds, the content of a held branch ({@link StoreWriter#heldBranches()}) and the draft
     * of another user included. An application must not take the commit id from a request unchecked.
     *
     * @param key  the document or entry
     * @param path the repository-relative path of a file of the document
     * @param at   a full commit id, the target branch of the document ({@link StoreReferences#target(DocumentKey)})
     *             for its tip, or a version reference of the document ({@link Version#reference()})
     * @return {@link StoreOutcome#OK} with the open content; {@link StoreOutcome#MALFORMED} for a path that belongs to
     *         no file of the document (detail {@code path: not a file of the document}) or an {@code at} of another
     *         form (detail {@code at: not a commit, the target branch or a version of the document}); the passed-on
     *         {@link de.cuioss.git.document.core.GitOutcome#NOT_FOUND} (detail {@code open: no such file}) for a missing
     *         commit, branch, version or file; the passed-on
     *         {@link de.cuioss.git.document.core.GitOutcome#REFUSED_BY_POLICY} for a blob above
     *         {@code store.binaries.max-size} ({@link StoreConfiguration.Binaries}), not opened;
     *         the passed-on {@link de.cuioss.git.document.core.GitOutcome#FAILED} for an I/O failure or an object JGit
     *         cannot read, naming the class of the exception only
     * @throws NullPointerException if an argument is {@code null}
     */
    public StoreResult<BinaryContent> open(DocumentKey key, String path, String at) {
        return clone.writes().open(key, path, at);
    }
}
