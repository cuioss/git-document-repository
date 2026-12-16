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
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RepositoryOperations;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The write path of one repository of the store: drafts per user and document (GDR-STORE-2) and the explicit save
 * with lease, conflicts and change detection and an optional per-attempt step (GDR-STORE-3, GDR-STORE-4,
 * GDR-STORE-5), the finalizing of a document onto {@code main} into a version (GDR-STORE-6), the expiry of
 * drafts (GDR-STORE-7), and the fetch of the remote, on demand or on the caller's schedule, that keeps the clone and
 * every {@link StoreIndex} over the writer current (GDR-STORE-9), and the subscription of in-process
 * {@link CommitListener}s to the new commits of a branch (GDR-STORE-10).
 * <p>
 * {@link #open} clones the remote of the repository into a bare clone if none exists yet, with the push reference
 * specifications {@link StoreReferences#PUSH_REF_SPECS} (never {@code refs/drafts/*}, ADR-0003) and the credentials of
 * the technical user, and opens the clone on a {@link de.cuioss.git.document.core.RefusingFS}, so no operation on the clone starts a process
 * (GDR-CORE-1). That covers the clone only: JGit 7.8.1 reads the user and system configuration through the process-wide
 * {@code SystemReader}, whose default runs {@code git} once per JVM to locate the system configuration, so an embedding
 * application that needs the guarantee for its whole JVM installs
 * {@link de.cuioss.git.document.core.RefusingFS#systemReader(org.eclipse.jgit.util.SystemReader)} before any JGit use. An
 * existing clone is reused only when every fetch and push destination of its {@code origin} is the registered remote;
 * a clone of another repository at the path is refused. Every commit identity comes from the section {@code commit}
 * of the configuration and the technical user.
 * <p>
 * Every save commit and every version commit is signed in the SSH signature format through the active
 * {@link SigningKeySource} under the key reference {@code signing.key} (GDR-STORE-12), and carries the trailer
 * {@code Actor} with the author's pseudonym followed by the trailers of the {@link Attestation} of the call, verbatim
 * and in their order, and, for an attestation marked by {@link Attestation#verified(Attestation)}, the trailer
 * {@code Identity-Verification: performed} (GDR-STORE-13); a version commit carries last the trailer
 * {@code Source-Commit} with the full id of the finalized source commit. The store reads the trailers of the
 * attestation once per save or finalize, before anything is read from or written to the clone, and never interprets them: a malformed
 * attestation, or one that lacks a key {@code commit.required-trailers} names, ends the call with
 * {@link StoreOutcome#MALFORMED} and a detail naming the position and the rule, never a key or a value, and the
 * exception an {@link Attestation#trailers()} throws propagates unchanged to the caller, nothing written in either
 * case. The public key is fetched at most once per save
 * or finalize, by the first attempt that writes a commit. A source that refuses or cannot be reached ends the save or
 * finalize with {@link StoreOutcome#REFUSED} or {@link StoreOutcome#UNAVAILABLE}, nothing pushed. Draft commits stay
 * unsigned and carry no trailers.
 * <p>
 * Every expected non-success is a {@link StoreResult} or a {@link SaveResult}; a Git outcome is passed on. Draft writes,
 * saves and finalizes take the shared side of the clone's maintenance lock, every save the lock of its draft, so the
 * saves of one draft run one after the other, and every save or finalize attempt and every fetch the transport lock;
 * the moved references of a save, a finalize or a fetch reach the index and then the listeners only after every lock
 * was released; the expiry, its
 * deletes and its garbage
 * collection, takes the exclusive side. The locks belong to the clone, not to the
 * writer: every writer of the JVM that opens the same git directory (by its real path) shares them, so the garbage
 * collection of one writer never runs while another writer of the clone holds objects not yet referenced. No
 * operation takes a credential: every fetch and push uses those of the technical user (GDR-STORE-8). The writer holds
 * the opened clone and releases it on {@link #close()}.
 * <p>
 * Opened with the {@link StoreProviders} of the start, the writer anchors through the active
 * {@link AnchorProvider} (GDR-STORE-15 to GDR-STORE-17): {@link #anchor()} runs a due check on demand, and
 * {@link StoreSchedules#anchorPeriodically} runs one every {@code anchor.retry-interval} and after every save, finalize and fetch on
 * the caller's executor. A due check pushes checkpoint tags {@code refs/tags/checkpoints/<n>} and notes under
 * {@code refs/notes/anchors/<provider>} in their own pushes, separately from save commits, under the transport lock;
 * the checkpoint and notes commits are signed like save commits and carry no identity trailers. A refusing or
 * unreachable provider never blocks or fails a save, a finalize or a fetch, which hand their due check to the executor
 * of the registered schedule.
 * <p>
 * The writer isolates none of the code it calls back: an exception of an {@link Attestation}, a {@link SaveStep}, an
 * {@link IndexContributor}, a {@link CommitListener} or an {@link AnchorProvider} propagates unchanged to the caller of
 * the operation that called it, and is documented on that operation. A save step's {@link java.io.UncheckedIOException}
 * is the one exception the writer turns into a result; when the contributors of several indexes throw in one
 * operation, the first exception propagates and the later ones are kept as suppressed, unless the first was created with
 * suppression disabled, which drops them ({@link Throwable#Throwable(String, Throwable, boolean, boolean)}); one instance
 * thrown by two of them
 * can instead propagate as the cause of an {@link IllegalArgumentException} ({@link StoreIndex}). An
 * operation whose events were emitted keeps what it pushed when a contributor or listener throws; every index of the
 * writer is called by that operation also when the contributor of another one throws, but then no listener is called,
 * and when a listener throws, the listeners after it are not called. A
 * listener so skipped receives the commit with a later save, finalize or fetch of the writer that moves a reference,
 * whichever branch that is, also one another listener makes from within its call; each other listener whose call an exception leaves
 * and each document whose contributor newly fails can delay it by at most one such operation, and a listener that keeps
 * failing never keeps it from its commits. An operation made from within a listener call can call other listeners,
 * and an exception one of them throws leaves that operation and, unless the calling listener handles it, the call of
 * the calling listener ({@link CommitListener}). A save or finalize given a {@link SaveReceipt} records what it wrote
 * there before the events are emitted, so its caller reads the commit and the version from the receipt when the exception replaced the result. On the
 * caller's executor, an exception ends the periodic fetch or the periodic anchoring that ran into it; the writer logs
 * that end once ({@code GIT_STORE-116}), and {@link FetchSchedule#failure()} or {@link AnchorSchedule#failure()}
 * returns the exception.
 *
 * @since 0.1
 */
public final class StoreWriter implements AutoCloseable {

    /** The detail of a clone whose remote is not the registered one; it names no URL, credential or path. */
    static final String FOREIGN_CLONE = "clone: remote does not match the registry";

    /** The detail of a configuration without the key reference of the commit signature. */
    static final String SIGNING_KEY_MISSING = "signing.key is missing";

    /** The detail of declared collections that hold one name twice; it names the argument, never the name. */
    static final String COLLECTIONS_DECLARED_TWICE = "collections: a name is declared twice";

    /** The name of the step argument in its null check. */
    private static final String STEP = "step";

    /** The name of the expected commit id argument in its null check. */
    private static final String EXPECTED_COMMIT_ID = "expectedCommitId";

    /** The name of the receipt argument in its null check. */
    private static final String RECEIPT = "receipt";

    /**
     * The opened clone and the parts that work on it, the writes that name an author among them; every operation
     * delegates to it.
     */
    private final StoreClone clone;

    /**
     * Creates the writer over an opened clone; only {@link CloneOpening#writer} calls it.
     *
     * @param clone the opened clone
     */
    StoreWriter(StoreClone clone) {
        this.clone = clone;
    }

    /**
     * Opens the write path of a repository, cloning its remote first if the bare clone does not exist yet, with the
     * providers selected at start: the signing key source signs every save and version commit under
     * {@code signing.key}, the person directory resolves the author pseudonym of every draft, save and finalize
     * (GDR-STORE-19), and the anchor provider, when one is active, anchors the version commits and checkpoints of the
     * repository (GDR-STORE-15).
     * <p>
     * Before the writer is returned, every branch of the clone is checked against the configured
     * {@code signing.allowed-signers} and held before a commit outside the paths of its key (GDR-STORE-26,
     * {@link #heldBranches()}).
     *
     * @param storeRepository the repository of the registry
     * @param gitDir          the git directory of the bare clone
     * @param user            the technical user: committer and holder of the transport credentials
     * @param configuration   the configuration of the store; {@code signing.key} must be set
     * @param collections     the declared collections of the repository, in declaration order; no name twice
     *                        (GDR-STORE-2)
     * @param providers       the selected providers ({@link StoreProviders#load} or {@link StoreProviders#select})
     * @param operations      the repository operations of {@code git-core}
     * @param clock           the clock of every commit time and of the due checks of the anchoring
     * @return {@link StoreOutcome#OK} with the writer; {@link StoreOutcome#MALFORMED} with the detail
     *         {@code collections: a name is declared twice} for collections that declare one name twice, checked with
     *         {@link StoreReferences#collections(List)}, or with the detail {@code signing.key is missing} for a
     *         configuration without the key reference, both checked before anything is cloned; or the passed-on Git
     *         outcome of the clone or of opening it, for example
     *         {@link de.cuioss.git.document.core.GitOutcome#UNREACHABLE}, {@link de.cuioss.git.document.core.GitOutcome#CREDENTIALS_INVALID},
     *         {@link de.cuioss.git.document.core.GitOutcome#REFUSED_BY_POLICY}, {@link de.cuioss.git.document.core.GitOutcome#FAILED}, or {@link de.cuioss.git.document.core.GitOutcome#NOT_A_REPOSITORY}
     *         with the detail {@code <alias>: clone: remote does not match the registry} for an existing clone whose
     *         remote is not the registered one; the non-success of reading a configured
     *         {@code signing.allowed-signers}, or the passed-on {@link de.cuioss.git.document.core.GitOutcome#FAILED} of a clone whose branches
     *         cannot be checked, the clone released; no detail names a URL, a credential, a key reference, a collection or
     *         a path
     * @throws NullPointerException if an argument or a collection is {@code null}
     */
    // operator-selected: AaIOFP3oAtdQWIZKzKJt: public API decided by the operator (collections argument)
    @SuppressWarnings("java:S107")
    public static StoreResult<StoreWriter> open(StoreRepository storeRepository, Path gitDir, TechnicalUser user,
            StoreConfiguration configuration, List<DocumentCollection> collections, StoreProviders providers,
            RepositoryOperations operations, Clock clock) {
        return CloneOpening.writer(CloneOpening.Arguments.withBackoff(storeRepository, gitDir, user, configuration,
                collections, operations, clock), providers);
    }

    /**
     * Returns the alias of the repository this writer writes to.
     *
     * @return the alias
     */
    public String alias() {
        return clone.alias();
    }

    /**
     * Resolves the pseudonym of a caller through the active {@link PersonDirectory} (GDR-STORE-19): the pseudonym every
     * draft, save and finalize of the caller is written under. The directory is asked on every call; nothing is
     * cached. The detail of a non-success is that of the directory, which names no authority, subject or address.
     * <p>
     * For a caller that {@linkplain Caller#expecting(String) expects} a pseudonym the answer of the directory must equal
     * it, which holds for every draft, save and finalize of that caller too: another answer is the passed-on
     * {@link de.cuioss.git.document.core.GitOutcome#CONFLICT} with the detail {@value Caller#IDENTITY_CHANGED}, nothing
     * read or written. An operation of several writes keeps one identity that way.
     *
     * @param caller the caller
     * @return {@link StoreOutcome#OK} with the pseudonym, or the non-success of the directory, for example
     *         {@link StoreOutcome#REFUSED} or {@link StoreOutcome#UNAVAILABLE}, or the conflict of an expected
     *         pseudonym the directory no longer answers
     * @throws NullPointerException if {@code caller} is {@code null}; an exception of the directory propagates
     *                              unchanged
     */
    public StoreResult<String> pseudonym(Caller caller) {
        return clone.authored().pseudonym(caller);
    }

    /**
     * Writes an intermediate save: the next commit of {@code refs/drafts/<pseudonym>/<collection>/<id>}, created at
     * the tip of the local target branch (else {@code main}) when the user has no draft of the document yet
     * (GDR-STORE-2). The draft stays in the clone and is never pushed; its commit is unsigned and carries no trailers.
     * <p>
     * The pseudonym is resolved first through the active {@link PersonDirectory} ({@link #pseudonym(Caller)}); a
     * non-success of the directory is returned passed on, with nothing read or written.
     *
     * @param caller  the caller, whose pseudonym names the draft reference and the commit's author
     * @param key     the document or entry
     * @param edits   the edits, applied onto the draft's current tree
     * @param message the commit message
     * @return {@link StoreOutcome#OK} with the full id of the draft commit, the non-success of the directory,
     *         {@link StoreOutcome#MALFORMED} for a pseudonym outside {@code [A-Za-z0-9-]+} or a
     *         {@link GitTreeEdit.PutBlob} among the edits (detail {@code edits: a put by blob id is not accepted}), or
     *         the passed-on Git outcome that prevented the write
     * @throws NullPointerException if an argument is {@code null}; an exception of the directory propagates unchanged
     */
    public StoreResult<String> draft(Caller caller, DocumentKey key, List<GitTreeEdit> edits, String message) {
        return clone.authored().draft(caller, key, edits, Map.of(), message);
    }

    /**
     * Writes an intermediate save with binaries: {@link #draft(Caller, DocumentKey, List, String)}, with each upload of
     * this writer ({@link #upload}) put at its path as a regular file that references the uploaded blob by its id, so
     * the content is never read into memory (GDR-STORE-27). Once the draft commit is written, the upload references of
     * the binaries are deleted: the draft keeps their blobs, and a handle cannot be used again.
     *
     * @param caller   the caller, whose pseudonym names the draft reference and the commit's author
     * @param key      the document or entry
     * @param edits    the edits, applied onto the draft's current tree
     * @param binaries the upload per path, possibly none; a path both name is refused by the commit writer
     * @param message  the commit message
     * @return the results of {@link #draft(Caller, DocumentKey, List, String)}, and {@link StoreOutcome#MALFORMED} with
     *         nothing written for a handle another writer issued (detail {@code binaries: not an upload of this writer}),
     *         one another running draft or save holds (detail {@code binaries: the upload is used by another call}) or
     *         one whose upload a draft or save consumed or the expiry deleted (detail
     *         {@code binaries: the upload was consumed})
     * @throws NullPointerException if an argument, a path or a handle is {@code null}; an exception of the directory
     *                              propagates unchanged
     */
    public StoreResult<String> draft(Caller caller, DocumentKey key, List<GitTreeEdit> edits,
            Map<String, BinaryRef> binaries, String message) {
        return clone.authored().draft(caller, key, edits, binaries, message);
    }

    /**
     * Writes the first intermediate save of a document: {@link #draft} only where the caller holds no draft of it. An
     * existing draft, also one another writer publishes during this call, is kept as it is and nothing is written, so
     * none of its edits is replaced (GDR-STORE-2). A caller that must not add onto a draft it has not seen uses this
     * call, such as one that saves again after a save of its own settled the draft.
     *
     * @param caller  the caller, whose pseudonym names the draft reference and the commit's author
     * @param key     the document or entry
     * @param edits   the edits, applied onto the tip of the local target branch, else of {@code main}
     * @param message the commit message
     * @return the results of {@link #draft}, or the passed-on {@link de.cuioss.git.document.core.GitOutcome#CONFLICT}
     *         when the caller holds a draft of the document
     * @throws NullPointerException if an argument is {@code null}; an exception of the directory propagates unchanged
     */
    public StoreResult<String> newDraft(Caller caller, DocumentKey key, List<GitTreeEdit> edits, String message) {
        return clone.authored().newDraft(caller, key, edits, Map.of(), message);
    }

    /**
     * Writes the first intermediate save of a document with binaries: {@link #newDraft(Caller, DocumentKey, List,
     * String)}, with the binaries put and their upload references deleted as by
     * {@link #draft(Caller, DocumentKey, List, Map, String)}.
     *
     * @param caller   the caller, whose pseudonym names the draft reference and the commit's author
     * @param key      the document or entry
     * @param edits    the edits, applied onto the tip of the local target branch, else of {@code main}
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
     * Uploads binary content of a declared length into the clone, streamed from the caller and never held whole in
     * memory (GDR-STORE-27). The content is stored as one blob, packed whole by {@code git-core}
     * ({@link de.cuioss.git.document.core.BlobStreams}), and kept by a reference {@code refs/uploads/<ulid>} of the
     * clone, which is never pushed, until a draft or save consumes the returned handle. An upload no draft or save
     * consumes is deleted by {@link #expireDrafts} once its time lies at or before the cutoff. The upload runs under
     * the shared side of the maintenance lock, like a draft.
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
     * The limit of the upload is {@code store.binaries.max-size} lowered by {@code limit}, such as the
     * {@code attachments.max-size} of a kind of document or the limit of a use like an image; a larger {@code limit}
     * leaves the configured one as it is, so a kind or a use never raises it. The declared length is checked against
     * that limit before a byte is read. The check sees every piece of the content while it streams and decides once it
     * was stored ({@link BinaryCheck}); a refusal creates no upload reference, and the stored blob is collected by the
     * next {@link #expireDrafts}.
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
     * 64 KiB stored whole is read piece by piece; JGit 7.8.1 rebuilds a blob stored as a delta in memory. The caller
     * closes the returned content.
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

    /**
     * Checks an attestation by the rules {@link #save} applies to it (GDR-STORE-13), saving nothing. An application
     * that answers a change that needs no save as saved uses this call, so a bad attestation gets the same answer
     * whether or not a commit is written.
     *
     * @param attestation what the application attests about the caller
     * @return {@link StoreOutcome#OK} without a value, or {@link StoreOutcome#MALFORMED} for a malformed attestation or
     *         one without a required trailer, with the detail {@link #save} returns for it
     * @throws NullPointerException if {@code attestation} is {@code null}; an exception of
     *                              {@link Attestation#trailers()} propagates unchanged
     */
    public StoreResult<Void> checkAttestation(Attestation attestation) {
        return clone.authored().checkAttestation(attestation);
    }

    /**
     * Lists the drafts of a user, sorted by reference name (GDR-STORE-2).
     *
     * @param pseudonym the pseudonym of the user
     * @return {@link StoreOutcome#OK} with the drafts, possibly none; {@link StoreOutcome#MALFORMED} for a pseudonym
     *         outside {@code [A-Za-z0-9-]+}; or the passed-on {@link de.cuioss.git.document.core.GitOutcome#FAILED}
     * @throws NullPointerException if {@code pseudonym} is {@code null}
     */
    public StoreResult<List<Draft>> drafts(String pseudonym) {
        Objects.requireNonNull(pseudonym, "pseudonym");
        return clone.writes().drafts(pseudonym);
    }

    /**
     * Saves the draft of the author for the document onto its target branch (GDR-STORE-3): the draft's changes as one
     * commit on the remote tip, pushed with lease by the technical user, re-applied onto a new tip up to
     * {@code save.max-attempts}; then the local target branch moves and the draft is deleted by compare-and-delete.
     * Between two attempts after a lost lease the save pauses, with a bounded backoff and jitter, outside the transport
     * lock and never after the last attempt, bounded together as GDR-STORE-3 states. Every changed path with an
     * expected blob id that differs on the fetched tip is a conflict (GDR-STORE-4, GDR-STORE-5); a changed path
     * without one overwrites a concurrent change.
     * <p>
     * An attempt whose commit would hold the tree the existing target branch already holds, because another writer made
     * the same change first or a step's edits restore the tip, writes and pushes none: the draft is deleted and the save
     * is {@link SaveResult.Saved} with that tip, and the attestation is recorded nowhere.
     * <p>
     * The save commit is signed through the active signing key source (GDR-STORE-12) and its message is the given
     * message followed by the trailer {@code Actor} with the author's pseudonym and the trailers of the attestation
     * (GDR-STORE-13); a blank message is replaced by the subject {@code Save <collection>/<id>}, and a message whose first paragraph is the
     * subject of a finalize of the document ({@code Finalize <collection>/<id> v<n>}) is
     * {@link StoreOutcome#MALFORMED}. The public key is fetched once, by the first attempt that writes a commit, so a
     * save that writes none, a draft without changes included, never asks the source. A source that refuses or cannot be reached, and a
     * signature that fails, end the save with no save commit written or pushed; the fetch that attempt ran before may
     * still have updated the clone, a moved remote target included, and those references are emitted to the index and
     * the listeners as after any fetch. A source that throws ends the save the same way, its exception propagating
     * after those references were emitted; an exception an {@link IndexContributor} or a {@link CommitListener} throws
     * there is added to it as suppressed.
     * <p>
     * The pseudonym is resolved first through the active {@link PersonDirectory} ({@link #pseudonym(Caller)}); a
     * non-success of the directory is returned passed on as {@link SaveResult.NotSaved}, with nothing read, written or
     * pushed and the attestation not read. An exception of the attestation's {@link Attestation#trailers()} propagates
     * unchanged before anything is read or
     * written. An exception of an {@link IndexContributor} or a {@link CommitListener} called after the save pushed its
     * commit propagates unchanged as well, in place of the result: the commit stays pushed and the draft deleted; every
     * index is still called, but after an exception of a contributor no listener of the save is, and after one of a
     * listener the listeners after it are not. A caller that must learn the commit then passes
     * a {@link SaveReceipt} ({@link #save(Caller, Attestation, DocumentKey, Map, String, SaveReceipt)}).
     *
     * @param caller          the caller, whose pseudonym names the draft reference, the commit's author and the
     *                        trailer {@code Actor}
     * @param attestation     what the application attests about the caller, written after {@code Actor}
     * @param key             the document or entry
     * @param expectedBlobIds the full blob id the caller loaded per repository-relative path; the zero id expects the
     *                        path to be absent; empty for no check
     * @param message         the commit message, before the trailers
     * @return {@link SaveResult.Saved} with the commit the target branch points at, {@link SaveResult.Conflicting}
     *         with every conflicting path, or {@link SaveResult.NotSaved} with the outcome that prevented the save, for
     *         example the non-success of the directory, {@link StoreOutcome#MALFORMED} for a malformed attestation (detail
     *         {@code attestation: trailer <n>: <rule>}), an attestation without a required trailer (detail
     *         {@code attestation: required trailer <n>: missing}), an invalid pseudonym, an expected blob id that is
     *         no full object id (detail {@code expectedBlobIds: not a full object id}, never the value), a finalize
     *         subject as the message, a message with a line that starts with {@code ---} (detail
     *         {@code message: a line starts with ---}, never the message) or a draft that holds a gitlink (a submodule entry, mode {@code 160000}) among its
     *         changed paths (detail {@code draft: a gitlink path cannot be saved}, nothing written or pushed, the draft
     *         kept), {@link StoreOutcome#REFUSED} for a
     *         signing key source that refuses or a key of another type than Ed25519, or with the detail
     *         {@code <target>: held before <commit id>} for a target branch held after the fetch of an attempt
     *         ({@link #heldBranches()}, GDR-STORE-26), or with the detail
     *         {@code <target>: outside the paths of its key or above 16 MiB, not pushed} for a save commit the store
     *         would hold the
     *         target before, nothing pushed,
     *         {@link StoreOutcome#UNAVAILABLE} for a signing key source that cannot be reached,
     *         {@link de.cuioss.git.document.core.GitOutcome#NOT_FOUND} for a missing draft,
     *         {@link de.cuioss.git.document.core.GitOutcome#REJECTED} after the last attempt lost its lease (detail
     *         {@code <target>: lease refused on every attempt (<n>)}), when the pause after a lost lease was interrupted
     *         (detail {@code <target>: lease refused, retry interrupted}, the interrupt flag set again), when the
     *         writer was closed during that pause (detail
     *         {@code <target>: lease refused, writer closed during the retry pause}) or at once
     *         for a permanent rejection of the push, for example by a protected branch or a hook,
     *         {@link de.cuioss.git.document.core.GitOutcome#UNREACHABLE} or
     *         {@link de.cuioss.git.document.core.GitOutcome#CREDENTIALS_INVALID}
     * @throws NullPointerException if an argument, a path or an expected blob id is {@code null}; an exception of the
     *                              directory propagates unchanged
     */
    public SaveResult save(Caller caller, Attestation attestation, DocumentKey key,
            Map<String, String> expectedBlobIds, String message) {
        return clone.authored().save(caller, attestation, key, expectedBlobIds, message, null, new SaveReceipt());
    }

    /**
     * Saves the draft of the caller for the document onto its target branch like
     * {@link #save(Caller, Attestation, DocumentKey, Map, String)} and records what it wrote in the caller's receipt
     * (GDR-STORE-10). The key is recorded once the pseudonym was resolved and the attestation's trailers were read and
     * checked, before anything is read from or written to the clone, so a save that ends before records no key; the
     * commit the target branch points at
     * after a {@link SaveResult.Saved}, the save commit or the tip of a save that wrote none, is recorded before the
     * moved references reach the indexes and the listeners. When an {@link IndexContributor} or a
     * {@link CommitListener} throws there, its exception replaces the result as in the receipt-less form, and the
     * receipt still holds the commit. A save that is not saved or conflicts records no commit.
     *
     * @param caller          the caller, whose pseudonym names the draft reference, the commit's author and the
     *                        trailer {@code Actor}
     * @param attestation     what the application attests about the caller, written after {@code Actor}
     * @param key             the document or entry
     * @param expectedBlobIds the full blob id the caller loaded per repository-relative path; the zero id expects the
     *                        path to be absent; empty for no check
     * @param message         the commit message, before the trailers
     * @param receipt         the receipt of this call, confined to its thread
     * @return the results of {@link #save(Caller, Attestation, DocumentKey, Map, String)}
     * @throws NullPointerException if an argument, a path or an expected blob id is {@code null}; an exception of the
     *                              directory propagates unchanged
     */
    public SaveResult save(Caller caller, Attestation attestation, DocumentKey key,
            Map<String, String> expectedBlobIds, String message, SaveReceipt receipt) {
        Objects.requireNonNull(receipt, RECEIPT).clear();
        return clone.authored().save(caller, attestation, key, expectedBlobIds, message, null, receipt);
    }

    /**
     * Saves the draft of the caller for the document onto its target branch like
     * {@link #save(Caller, Attestation, DocumentKey, Map, String)}, with a per-attempt step (GDR-STORE-3); the
     * commit that carries the step's edits is signed and carries the identity trailers. The step runs on every
     * attempt, the first and each re-application onto a new tip, after the conflict check; it sees the tip and the tree
     * the draft's changes produce on it through a read-only {@link SaveStep.Attempt}. Its {@link SaveStep.Edits} are
     * written into the same single save commit, whose only parent stays the tip, an edit on a path the draft also
     * changed replacing the draft's edit. A draft without changes writes no commit and calls no step. The step runs
     * under the locks of the save, so every other operation of the clone waits for it: it is expected to return within
     * milliseconds, and one that calls {@link #expireDrafts} gets {@link StoreOutcome#REFUSED} instead of a deadlock.
     * <p>
     * An exception of the step other than an {@link java.io.UncheckedIOException} is not caught: it propagates
     * unchanged to the caller with nothing pushed, the draft and the remote target branch unchanged and the locks of the
     * save released. The references the fetch of that attempt moved in the clone still reach the indexes and the
     * listeners before it propagates; an exception an {@link IndexContributor} or a {@link CommitListener} throws there
     * is added to it as suppressed.
     *
     * @param caller          the user who saves; the pseudonym the directory holds for them names the draft
     *                        reference, the commit's author and the trailer {@code Actor}
     * @param attestation     what the application attests about the caller, written after {@code Actor}
     * @param key             the document or entry
     * @param expectedBlobIds the full blob id the caller loaded per repository-relative path; the zero id expects the
     *                        path to be absent; empty for no check
     * @param message         the commit message, before the trailers
     * @param step            the per-attempt step
     * @return the results of {@link #save(Caller, Attestation, DocumentKey, Map, String)}, the non-success of the
     *         directory included, and
     *         {@link SaveResult.NotSaved} with
     *         the outcome a {@link SaveStep.Refusal} carries, {@link StoreOutcome#REFUSED} by default and for example
     *         {@link StoreOutcome#MALFORMED} for a step that checks the produced content, and the fixed detail
     *         {@code <target>: step: refused} for that refusal,
     *         or with the passed-on {@link de.cuioss.git.document.core.GitOutcome#FAILED} and the detail
     *         {@code <target>: step: java.io.UncheckedIOException} for a step, or a read of its
     *         {@link SaveStep.Attempt}, that threw an {@link java.io.UncheckedIOException}, without a further
     *         attempt; in both cases nothing is pushed, the draft stays unchanged and so does the target branch on the
     *         remote, while the fetch that attempt ran before the step may still have moved the local mirror of the
     *         target in the clone, emitted to the index and the listeners as after any fetch
     * @throws NullPointerException if an argument, a path or an expected blob id is {@code null}; an exception of the
     *                              directory propagates unchanged
     */
    public SaveResult save(Caller caller, Attestation attestation, DocumentKey key,
            Map<String, String> expectedBlobIds, String message, SaveStep step) {
        return clone.authored().save(caller, attestation, key, expectedBlobIds, message,
                Objects.requireNonNull(step, STEP), new SaveReceipt());
    }

    /**
     * Saves the draft of the caller for the document onto its target branch with a per-attempt step like
     * {@link #save(Caller, Attestation, DocumentKey, Map, String, SaveStep)}, and records what it wrote in the caller's
     * receipt as {@link #save(Caller, Attestation, DocumentKey, Map, String, SaveReceipt)} does. The key is recorded
     * before the first attempt, so a step may replace it with the key under which the write is found from then on, and
     * the commit before the moved references reach the indexes and the listeners.
     *
     * @param caller          the user who saves; the pseudonym the directory holds for them names the draft
     *                        reference, the commit's author and the trailer {@code Actor}
     * @param attestation     what the application attests about the caller, written after {@code Actor}
     * @param key             the document or entry
     * @param expectedBlobIds the full blob id the caller loaded per repository-relative path; the zero id expects the
     *                        path to be absent; empty for no check
     * @param message         the commit message, before the trailers
     * @param step            the per-attempt step
     * @param receipt         the receipt of this call, confined to its thread
     * @return the results of {@link #save(Caller, Attestation, DocumentKey, Map, String, SaveStep)}
     * @throws NullPointerException if an argument, a path or an expected blob id is {@code null}; an exception of the
     *                              directory propagates unchanged
     */
    public SaveResult save(Caller caller, Attestation attestation, DocumentKey key,
            Map<String, String> expectedBlobIds, String message, SaveStep step, SaveReceipt receipt) {
        Objects.requireNonNull(receipt, RECEIPT).clear();
        return clone.authored().save(caller, attestation, key, expectedBlobIds, message,
                Objects.requireNonNull(step, STEP), receipt);
    }

    /**
     * Finalizes a document or numbered entry into its next version (GDR-STORE-6): merges its saved state into
     * {@code main} as one version commit, stores the version as the Git tag {@code refs/tags/<collection>/<id>/v<n>}
     * on that commit, {@code n} counting the versions of the document from 1, and pushes {@code main} with lease and
     * then the version reference. For a per-document collection the version commit merges the working branch into
     * {@code main}, with both tips as its parents; for a numbered collection it takes only the entry's paths from the
     * collection branch onto {@code main}, its only parent. Its message is {@code Finalize <collection>/<id> v<n>},
     * composed by the store, followed by the trailer {@code Actor} of the user who finalizes, the trailers of the
     * attestation, the trailer {@code Identity-Verification: performed} for an attestation marked as verified
     * (GDR-STORE-13) and, last, the trailer {@code Source-Commit} with the full id of the finalized source commit; its
     * author is that user, and it is signed through the active signing key source
     * (GDR-STORE-12), whose public key is fetched once, by the first attempt that writes a version commit; a finalize
     * that only pushes the missing reference of a merged version never asks the source.
     * <p>
     * The finalize runs under the shared side of the clone's maintenance lock, each attempt, from the fetch to the push
     * of the version reference, under its transport lock. A lost lease of {@code main} starts the next attempt, up to
     * {@code save.max-attempts}, after a pause with a bounded backoff and jitter, outside the transport lock and never
     * after the last attempt, bounded together as GDR-STORE-3 states. When {@code main} moved on the remote and the
     * version reference is missing there, a repeated finalize creates and pushes the missing reference on the version
     * commit instead of merging again, and reports in {@link Version#newerSaveExists()} whether the working or
     * collection branch moved on since that commit. A push of the version reference the remote refuses is checked by a
     * fetch of that reference: when the remote holds it at the version commit already, the finalize is complete. A
     * version reference on the remote is never moved or deleted; a local version reference whose push of {@code main}
     * failed for any reason, a lost lease included, is deleted again at once, best effort: a delete that fails is only
     * logged and leaves the reference to the next pruning fetch. A numbered finalize copies the entry's paths onto
     * {@code main} only when {@code main} did not change them since the previous version.
     * <p>
     * This form finalizes the tip of the working or collection branch as each attempt finds it after its fetch, so a
     * save that moves the branch between a caller's save and this finalize is finalized with it. A caller that
     * finalizes what it saved uses {@link #finalizeVersion(Caller, Attestation, DocumentKey, String)}, pinned to the
     * commit of that save.
     * <p>
     * An exception of the attestation's {@link Attestation#trailers()} propagates unchanged before anything is fetched,
     * written or pushed. An exception of an {@link IndexContributor} or a {@link CommitListener} called after the
     * finalize pushed propagates unchanged as well, in place of the result: the references the finalize pushed stay
     * pushed; every index is still called, but after an exception of a contributor no listener of the finalize is, and
     * after one of a listener the listeners after it are not. When {@code main} was pushed and
     * the push of the version reference failed, the result the exception replaced was {@link StoreOutcome#INCOMPLETE},
     * so only {@code main} is pushed. While the remote lacks the version reference, a later finalize of the same key
     * pushes it on that version commit; when the remote holds the reference at another commit, the later finalize counts
     * that version and finalizes into the next one. A caller that must learn the version then passes a
     * {@link SaveReceipt} ({@link #finalizeVersion(Caller, Attestation, DocumentKey, SaveReceipt)}). An exception of the
     * {@link SigningKeySource} propagates
     * with nothing pushed, after the references the fetch of that attempt moved in the clone reached the indexes and
     * the listeners; an exception an {@link IndexContributor} or a {@link CommitListener} throws there is added to it
     * as suppressed.
     * <p>
     * The pseudonym of the user who finalizes is resolved first through the active {@link PersonDirectory}
     * ({@link #pseudonym(Caller)}); a non-success of the directory is returned passed on, with nothing fetched, written
     * or pushed and the attestation not read.
     * <p>
     * The method is not named {@code finalize}, which would read as {@link Object}'s finalizer.
     *
     * @param caller      the user who finalizes, whose pseudonym is the author of the version commit and its trailer
     *                    {@code Actor}
     * @param attestation what the application attests about that user, written after {@code Actor}
     * @param key         the document or numbered entry
     * @return {@link StoreOutcome#OK} with the {@link Version}; the non-success of the directory;
     *         {@link StoreOutcome#INCOMPLETE} with the detail
     *         {@code <reference>: not pushed (<outcome>)} when {@code main} moved and the push of the version reference
     *         failed or the remote holds the reference at another commit; {@link StoreOutcome#MALFORMED} for a
     *         malformed attestation (detail {@code attestation: trailer <n>: <rule>}), an attestation without a
     *         required trailer (detail {@code attestation: required trailer <n>: missing}), content without versions,
     *         a pseudonym outside {@code [A-Za-z0-9-]+} or a gitlink among the paths the finalize would write (detail
     *         {@code entry: a gitlink path cannot be finalized}); {@link StoreOutcome#REFUSED} with the detail
     *         {@code version: the highest version number 999999999 is reached} when the next version would exceed
     *         {@link StoreReferences#MAX_VERSION_NUMBER}, nothing written or pushed; {@link StoreOutcome#REFUSED} with
     *         the detail {@code <branch>: held before <commit id>} when the working or collection branch or
     *         {@code main} is held after the fetch of an attempt ({@link #heldBranches()}, GDR-STORE-26), nothing
     *         written or pushed; {@link StoreOutcome#REFUSED} with the detail
     *         {@code refs/heads/main: outside the paths of its key or above 16 MiB, not pushed} for a version commit
     *         the store would
     *         hold {@code main} before, nothing pushed; {@link StoreOutcome#REFUSED} or
     *         {@link StoreOutcome#UNAVAILABLE} for a signing key source that refuses or cannot be reached, or
     *         {@link StoreOutcome#REFUSED} for a key of another type than Ed25519, nothing pushed; the passed-on
     *         {@link de.cuioss.git.document.core.GitOutcome#NOT_FOUND} for a missing working or collection branch,
     *         {@link de.cuioss.git.document.core.GitOutcome#CONFLICT} with the number of conflicting paths for a
     *         conflicting merge or with the number of entry paths {@code main} changed since the previous version,
     *         {@link de.cuioss.git.document.core.GitOutcome#REJECTED} for a refused push of
     *         {@code main}, after every attempt lost its lease (detail
     *         {@code refs/heads/main: lease refused on every attempt (<n>)}) or when the pause after a lost lease was
     *         interrupted (detail {@code refs/heads/main: lease refused, retry interrupted}, the interrupt flag set
     *         again) or when the writer was closed during that pause (detail
     *         {@code refs/heads/main: lease refused, writer closed during the retry pause}), or the passed-on outcome
     *         that ended the finalize, for
     *         example {@link de.cuioss.git.document.core.GitOutcome#UNREACHABLE}; no detail names a path, a content or
     *         a pseudonym
     * @throws NullPointerException if an argument is {@code null}; an exception of the directory propagates unchanged
     */
    public StoreResult<Version> finalizeVersion(Caller caller, Attestation attestation, DocumentKey key) {
        return clone.authored().finalizeVersion(caller, attestation, key, null, new SaveReceipt());
    }

    /**
     * Finalizes a document or numbered entry into its next version like
     * {@link #finalizeVersion(Caller, Attestation, DocumentKey)} and records what it wrote in the caller's receipt
     * (GDR-STORE-10). The key is recorded before anything is fetched; the version commit once {@code main} holds it,
     * also for an {@link StoreOutcome#INCOMPLETE} finalize, and the {@link Version} of a complete finalize, both before
     * the moved references reach the indexes and the listeners. When an {@link IndexContributor} or a
     * {@link CommitListener} throws there, its exception replaces the result as in the receipt-less form, and the
     * receipt still holds the version, or the commit of {@code main} without its version reference.
     *
     * @param caller      the user who finalizes, whose pseudonym is the author of the version commit and its trailer
     *                    {@code Actor}
     * @param attestation what the application attests about that user, written after {@code Actor}
     * @param key         the document or numbered entry
     * @param receipt     the receipt of this call, confined to its thread
     * @return the results of {@link #finalizeVersion(Caller, Attestation, DocumentKey)}
     * @throws NullPointerException if an argument is {@code null}; an exception of the directory propagates unchanged
     */
    public StoreResult<Version> finalizeVersion(Caller caller, Attestation attestation, DocumentKey key,
            SaveReceipt receipt) {
        Objects.requireNonNull(receipt, RECEIPT).clear();
        return clone.authored().finalizeVersion(caller, attestation, key, null, receipt);
    }

    /**
     * Finalizes a document or numbered entry pinned to the commit a save wrote (GDR-STORE-6), as
     * {@link #finalizeVersion(Caller, Attestation, DocumentKey)} does, with one difference: every attempt, after its
     * fetch and before it writes anything, compares the tip of the working or collection branch with
     * {@code expectedCommitId} and refuses the finalize when they differ, and the merge input is that commit itself, so
     * the version holds exactly the saved commit. A save of the same document by another writer or clone after the
     * caller's save therefore refuses the finalize instead of being finalized under the caller's attestation; the check
     * is a comparison of the fetched tip, not a lease on the branch. The pin guards the writing of a new version commit
     * only: a merged version of the same number whose reference is missing is completed by its reference as before,
     * whatever the pin, since that finalizes nothing new. The {@link Version} of such a completion names that earlier
     * version commit and its number, not {@code expectedCommitId}, and {@link Version#newerSaveExists()} tells whether
     * {@code expectedCommitId} is newer than that version, comparing the pinned commit, not the fetched tip of the
     * branch, with what the version merged, and is {@code true} when the clone does not hold
     * {@code expectedCommitId} as a commit; a caller that gets
     * {@code newerSaveExists} {@code true} finalizes again to make its saved commit the next version. This is the
     * form for a caller that saves and then finalizes what it saved.
     *
     * @param caller           the user who finalizes, whose pseudonym is the author of the version commit and its
     *                         trailer {@code Actor}
     * @param attestation      what the application attests about that user, written after {@code Actor}
     * @param key              the document or numbered entry
     * @param expectedCommitId the full id of the commit to finalize, 40 lower-case hexadecimal digits, as
     *                         {@link SaveResult.Saved} returns it
     * @return the results of {@link #finalizeVersion(Caller, Attestation, DocumentKey)}, the non-success of the
     *         directory included, among them
     *         {@link StoreOutcome#OK} with a {@link Version} that names an earlier version commit whose missing
     *         reference this finalize completed, and {@link StoreOutcome#MALFORMED} with the detail
     *         {@code expectedCommitId: not a full commit id} for an id of another form, or the passed-on
     *         {@link de.cuioss.git.document.core.GitOutcome#CONFLICT} with the detail
     *         {@code <branch>: no longer points to the saved commit} when the branch moved, nothing written or pushed;
     *         an exception of an {@link IndexContributor} or a {@link CommitListener} replaces the result as in
     *         {@link #finalizeVersion(Caller, Attestation, DocumentKey)}: the references the finalize pushed stay
     *         pushed, after an {@link StoreOutcome#INCOMPLETE} finalize {@code main} without the version reference,
     *         which a later finalize of the same key pushes while the remote lacks it; when the remote holds the
     *         reference at another commit, the later finalize counts that version and takes the next number
     * @throws NullPointerException if an argument is {@code null}; an exception of the directory propagates unchanged
     */
    public StoreResult<Version> finalizeVersion(Caller caller, Attestation attestation, DocumentKey key,
            String expectedCommitId) {
        return clone.authored().finalizeVersion(caller, attestation, key,
                Objects.requireNonNull(expectedCommitId, EXPECTED_COMMIT_ID), new SaveReceipt());
    }

    /**
     * Finalizes a document or numbered entry pinned to the commit a save wrote, like
     * {@link #finalizeVersion(Caller, Attestation, DocumentKey, String)}, and records what it wrote in the caller's
     * receipt as {@link #finalizeVersion(Caller, Attestation, DocumentKey, SaveReceipt)} does. A caller that saves with
     * a receipt and then finalizes what it saved may pass the same receipt to both; each call empties it first, so it
     * then holds what the finalize recorded: the version after a complete finalize, the version commit alone after an
     * {@link StoreOutcome#INCOMPLETE} one, and no commit after a finalize that reached no version commit on
     * {@code main}, although the save's commit stays pushed.
     *
     * @param caller           the user who finalizes, whose pseudonym is the author of the version commit and its
     *                         trailer {@code Actor}
     * @param attestation      what the application attests about that user, written after {@code Actor}
     * @param key              the document or numbered entry
     * @param expectedCommitId the full id of the commit to finalize, 40 lower-case hexadecimal digits, as
     *                         {@link SaveResult.Saved} returns it
     * @param receipt          the receipt of this call, confined to its thread
     * @return the results of {@link #finalizeVersion(Caller, Attestation, DocumentKey, String)}
     * @throws NullPointerException if an argument is {@code null}; an exception of the directory propagates unchanged
     */
    public StoreResult<Version> finalizeVersion(Caller caller, Attestation attestation, DocumentKey key,
            String expectedCommitId, SaveReceipt receipt) {
        Objects.requireNonNull(receipt, RECEIPT).clear();
        return clone.authored().finalizeVersion(caller, attestation, key,
                Objects.requireNonNull(expectedCommitId, EXPECTED_COMMIT_ID), receipt);
    }

    /**
     * Deletes every draft unchanged for {@code drafts.expiry} and removes the objects reachable only from deleted
     * references (GDR-STORE-7): a draft whose tip has a committer time at or before {@code now} minus
     * {@code drafts.expiry} (UTC) is deleted by compare-and-delete expecting that tip, so a draft changed meanwhile is
     * kept. Every upload reference of {@link #upload} whose upload time lies at or before the same cutoff is deleted the
     * same way, also one no draft or save consumed; then a garbage collection runs. All run under the exclusive side of
     * the clone's maintenance lock, so no upload, draft write or save of this writer runs meanwhile.
     * <p>
     * The expiry never waits for that lock: while a draft write, a save, a finalize or another expiry of the clone holds
     * it, the expiry ends at once as the passed-on {@link de.cuioss.git.document.core.GitOutcome#CONFLICT} with the
     * detail {@code maintenance: the lock is held by another operation, retry later}, nothing deleted and no garbage
     * collected, and the caller retries later. The exclusive side cannot be taken by a thread that holds the shared
     * side: a call from a {@link SaveStep} or another callback that runs under the locks of an operation of the clone is
     * refused first, instead of waiting for itself.
     *
     * @param now the current time
     * @return {@link StoreOutcome#OK} with the full names of the deleted draft references, sorted, possibly none;
     *         {@link StoreOutcome#REFUSED} with the detail
     *         {@code maintenance: re-entered from a callback that holds the shared lock} for a call from a thread that
     *         holds the shared side of the maintenance lock; {@link StoreOutcome#MALFORMED} with the detail
     *         {@code now: out of range for drafts.expiry} when {@code now} or {@code now} minus {@code drafts.expiry}
     *         lies outside the range of {@link java.time.OffsetDateTime}, such as {@link Instant#MAX}, with no draft
     *         deleted and no garbage collected; or the passed-on
     *         {@link de.cuioss.git.document.core.GitOutcome#CONFLICT} with the detail
     *         {@code maintenance: the lock is held by another operation, retry later} when another operation of the
     *         clone holds the maintenance lock, or when another garbage collection holds
     *         {@code gc.pid}, or {@link de.cuioss.git.document.core.GitOutcome#FAILED} of a failed read, delete or
     *         garbage collection
     * @throws NullPointerException if {@code now} is {@code null}
     */
    public StoreResult<List<String>> expireDrafts(Instant now) {
        return clone.writes().expireDrafts(now);
    }

    /**
     * Fetches the remote into the clone (GDR-STORE-9): every branch of the remote into the clone-only
     * {@code refs/fetched/heads/<branch>}, every Git tag and note mirrored, with the credentials of the technical user,
     * and every fetched branch, Git tag and note the remote deleted pruned; drafts and applied-draft references are
     * never pruned. Then every branch of the clone moves to its fetched tip, or is deleted when the remote deleted it,
     * unless it is held before a commit outside the paths of its key (GDR-STORE-26, {@link #heldBranches()}): the
     * configured {@code signing.allowed-signers} is read again, and a held branch moves to its held tip only. The
     * fetch runs under the shared side of the clone's maintenance
     * lock and under its transport lock; after both were released, the moved references are handed to every
     * {@link StoreIndex} opened over this writer, which refreshes. A fetch that moved no reference still lets an index
     * whose last refresh failed retry it; the listeners are called only for moved references. An exception of an
     * {@link IndexContributor} or a {@link CommitListener} propagates unchanged to the caller; the clone keeps what the
     * fetch mirrored. Every index is still called, but after an exception of a contributor no listener of the fetch
     * is, and after one of a listener the listeners after it are not.
     *
     * @return {@link StoreOutcome#OK} with the full names of the references of the clone the fetch moved, created or
     *         deleted, sorted, possibly none, never a {@code refs/fetched/} reference; the non-success of reading a
     *         configured {@code signing.allowed-signers}, for example {@link StoreOutcome#MALFORMED}, with no branch
     *         moved by the hold, though a branch the remote deleted is pruned by then and reaches the indexes and
     *         listeners; or the passed-on Git outcome of the fetch, for example
     *         {@link de.cuioss.git.document.core.GitOutcome#UNREACHABLE} or
     *         {@link de.cuioss.git.document.core.GitOutcome#CREDENTIALS_INVALID}, or
     *         {@link de.cuioss.git.document.core.GitOutcome#FAILED} for a clone the hold cannot read
     */
    public StoreResult<List<String>> fetch() {
        return clone.schedules().fetch();
    }

    /**
     * Returns the periodic work of this writer on the caller's executor: {@link StoreSchedules#fetchPeriodically} runs
     * {@link #fetch()} at {@code fetch.interval} (GDR-STORE-9) and {@link StoreSchedules#anchorPeriodically} runs the
     * due check of {@link #anchor()} at {@code anchor.retry-interval} (GDR-STORE-17). The writer starts no thread of its
     * own.
     *
     * @return the periodic work
     */
    public StoreSchedules schedules() {
        return new StoreSchedules(clone.schedules());
    }

    /**
     * Runs one due check of the anchoring on the calling thread (GDR-STORE-15, GDR-STORE-16, GDR-STORE-17). Without an
     * active anchor provider nothing is anchored. Otherwise the due check fetches, pushes the checkpoint tag and the
     * notes a former due check kept because their push failed, creates a checkpoint when
     * {@code anchor.checkpoint-interval} has passed since the previous one and a reference it lists changed, and asks
     * the provider for a proof of every pending subject, the commit of each version (unless
     * {@code anchor.versions} is {@code false}) and each checkpoint without a note in
     * {@code refs/notes/anchors/<provider>}, oldest first; each proof is written as a base64 note and pushed with lease
     * right after. A refusal of the provider or a failed push leaves the subject pending and is logged once
     * ({@code GIT_STORE-111}); an empty proof counts as a refusal of the provider. An exception of the provider is not
     * caught: it ends the due check with the subject pending and propagates unchanged to the caller. The references the
     * fetch of the due check moved reach the indexes and the listeners also when the due check ends early or by an
     * exception, and an exception of an {@link IndexContributor} or a {@link CommitListener} called there propagates
     * as well.
     * <p>
     * A call inside a callback whose thread holds a lock of the clone, a {@link SaveStep} (under the shared maintenance
     * lock and the transport lock of its save), an {@link IndexContributor} under the locks of its operation or an
     * {@link AnchorProvider} call (under the anchoring lock of its due check), is refused before the anchoring lock is
     * requested, as {@link #close()} is, since it would wait for a due check that waits for the callback's lock in
     * turn. The refusal does not wait, logs nothing and reaches no index and no listener.
     *
     * @return {@link StoreOutcome#OK} with the anchored and the pending subjects; or the non-success that ended the
     *         due check before any subject was asked for, for example the passed-on outcome of its fetch, the passed-on
     *         {@link de.cuioss.git.document.core.GitOutcome#FAILED} for a clone or a fetched commit the hold of that
     *         fetch cannot read (GDR-STORE-26), {@link StoreOutcome#INCOMPLETE} with the detail
     *         {@code anchor: <class name of the exception>} for an {@link java.io.IOException} or a JGit
     *         {@code LargeObjectException} of the clone while it repaired or planned, {@link StoreOutcome#REFUSED} with
     *         the detail {@code anchor: the writer is closed} after {@link #close()}, or {@link StoreOutcome#REFUSED}
     *         with the detail {@code anchor: refused inside a callback that holds a lock of the clone} for a call from a
     *         thread that holds a lock of the clone
     */
    public StoreResult<Anchoring> anchor() {
        return clone.schedules().anchor();
    }

    /**
     * The result of a due check of the anchoring.
     *
     * @param anchored the full ids of the commits whose note this due check pushed, in order
     * @param pending  the full ids of the commits left without a pushed proof, oldest first, retried by the next due
     *                 check
     * @since 0.1
     */
    public record Anchoring(List<String> anchored, List<String> pending) {

        /**
         * Copies the lists.
         *
         * @param anchored the anchored commits
         * @param pending  the pending commits
         * @throws NullPointerException if a list or an element is {@code null}
         */
        public Anchoring {
            anchored = List.copyOf(anchored);
            pending = List.copyOf(pending);
        }
    }

    /**
     * Subscribes an in-process listener to the new commits of a branch (GDR-STORE-10). The listener is called with each
     * new commit of the branch, oldest first, after every save or finalize this writer pushed onto it and after every
     * fetch of this writer that moved it, on the thread of that operation, once it released every lock of the store
     * and every index over this writer was called. When an {@link IndexContributor} threw, an index may not hold the
     * commit when the listener is called: an index whose refresh threw keeps its previous state until a later save, finalize or fetch
     * refreshes it, and the document the contributor threw on keeps its previous entry while its content is unchanged.
     * The subscription starts at the tip the branch has in the clone
     * now, or at the tip of every branch of the clone when the branch does not exist yet; every commit reachable from
     * the branch and not from that start is delivered once, whatever order the events of concurrent operations arrive
     * in. The subscription is registered before its start is read, so a commit an operation moved the branch to while
     * the listener subscribes is never missed. What the subscription delivered is kept in memory only, so nothing older
     * than the subscription is delivered, also not by a new writer over the same clone. A listener is not isolated
     * (GDR-STORE-10): an exception it throws propagates unchanged to the caller of the save, finalize or fetch that
     * triggered it, or of this method when the subscription delivers a move queued while it started; the commit stays
     * pushed and the remaining listeners of that commit are not called. The move is queued for every subscription of
     * the branch once every index was called, also when one threw, and before any listener is called, so a
     * subscription whose listener was not called, because another listener or an {@link IndexContributor} threw,
     * receives the commit with a later save, finalize or fetch of this writer that moves a reference, whichever branch
     * it moves, also one another listener makes from within its call; each other listener whose call an exception
     * leaves and each document whose contributor newly fails can delay it by at most one such operation. An operation a
     * listener makes from within its call can call other listeners, those of the branches it moves and those it catches
     * up, but no listener whose call is in progress on that thread; an exception one of them throws ends that operation
     * and, unless the calling listener handles it, the calling listener's call, which then counts as a call left by an
     * exception. The listeners are called in ascending order of when a call of theirs was last left by an exception,
     * one whose calls never were first and equal ones in the order they subscribed, so such a listener goes behind every
     * listener whose call no exception has left since, and a listener that keeps failing never keeps another from being
     * handed its commits. Every commit of the move a listener was handed when an exception left its call, the one of
     * that call included, counts as delivered and is not delivered again; the later
     * commits of that move stay queued and are delivered, oldest first, by the next delivery of the subscription, also
     * when its move no longer reaches them. When the exception leaves
     * this method, the subscription is closed first, so no listener stays registered without a subscription the caller
     * could close, and the commits still queued are never delivered. A listener on a periodic fetch ends that schedule
     * ({@link StoreSchedules#fetchPeriodically}).
     *
     * @param branch   the branch, by its full name ({@code refs/heads/main}) or its name below {@code refs/heads/}
     * @param listener the listener
     * @return the subscription; closing it unsubscribes the listener
     * @throws NullPointerException if an argument is {@code null}
     */
    public CommitListener.Subscription subscribe(String branch, CommitListener listener) {
        Objects.requireNonNull(branch, "branch");
        Objects.requireNonNull(listener, "listener");
        return clone.subscribe(branch, listener);
    }

    /**
     * Returns the opened bare clone of this writer, for the reads of a component attached to the writer, such as a
     * person directory or a catalog that reads the clone the writer keeps current. Every write goes through the writer
     * only: a reference moved or an object written through the returned repository bypasses the locks, the lease, the
     * signature and the events of the store. The repository belongs to the writer, which releases it on
     * {@link #close()}; the caller never closes it, and does not use it after the writer was closed.
     *
     * <p>
     * A branch of the returned repository, {@code refs/heads/<branch>}, is moved by the writer only: a branch held
     * before a commit outside the paths of its key (GDR-STORE-26) stays at its held tip, or is absent when no commit of
     * it can be read, and the commits the remote holds beyond are below the clone-only
     * {@code refs/fetched/heads/<branch>}, which a component does not read ({@link #heldBranches()}). The hold is no
     * verification of the commits: without a restricted key in {@code signing.allowed-signers} it checks none, and
     * with one it still passes an unsigned commit, or one of an unknown or expired key, of at most 16 MiB. A component
     * that needs verified commits verifies them ({@link VerifySignatures}).
     *
     * @return the opened bare clone
     */
    public Repository repository() {
        return clone.repository();
    }

    /**
     * Returns the branches of the clone held before a commit outside the paths of its key (GDR-STORE-26), sorted by
     * branch, as the last open or fetch of the writer left them. A branch is held when the configured
     * {@code signing.allowed-signers}, read on every open and fetch, restricts a key to paths and a commit signed with
     * that key, valid at its committer time, changes a path outside them, and no later commit signed with an
     * unrestricted key restores the files it changed outside its paths, as GDR-STORE-26 defines restored. While a key
     * is restricted, a commit above 16 MiB holds its branch in the same way whoever signed it: it is not verified, and
     * every path it changes counts as outside; one that changes no file holds nothing. The clone's branch stays at the
     * newest commit of its first-parent chain that reaches no such commit, the index and the listeners read nothing
     * beyond, and a save or finalize onto the branch is refused with {@link StoreOutcome#REFUSED}; a new checkpoint is
     * not created while any branch is held. The hold is released by the fetch after which the remote branch no longer reaches an
     * unrestored commit, or is gone. The list names branches and commit ids only, never a key, a principal or a
     * path.
     *
     * @return the held branches, possibly none
     */
    public List<HeldBranch> heldBranches() {
        return clone.heldBranches();
    }

    /**
     * A branch of the clone held before a commit outside the paths of its key (GDR-STORE-26).
     *
     * @param branch            the full name of the branch, {@code refs/heads/<branch>}
     * @param heldCommitId      the full id of the commit the branch of the clone points at; {@code null} when no commit
     *                          of the branch can be read and the branch is absent from the clone
     * @param offendingCommitId the full id of the oldest commit that changes a path outside the paths of its key, or
     *                          is above the size bound of {@link #heldBranches()}, and is not restored as seen from the
     *                          next commit of the first-parent chain after the held one; a commit further on may already
     *                          restore it
     * @since 0.1
     */
    public record HeldBranch(String branch, @Nullable String heldCommitId, String offendingCommitId) {

        /**
         * Checks the components.
         *
         * @param branch            the branch
         * @param heldCommitId      the held commit, or {@code null}
         * @param offendingCommitId the offending commit
         * @throws NullPointerException if {@code branch} or {@code offendingCommitId} is {@code null}
         */
        public HeldBranch {
            Objects.requireNonNull(branch, "branch");
            Objects.requireNonNull(offendingCommitId, "offendingCommitId");
        }
    }

    /**
     * Returns the opened clone with its repository and its notification seam, for the index over this writer. The
     * accessor is not named {@code clone()}, which would override {@link Object#clone()} with weaker access.
     *
     * @return the clone
     */
    StoreClone storeClone() {
        return clone;
    }

    /**
     * Releases the opened clone: sets its closed flag under the anchoring lock, so a due check handed to the caller's
     * executor and run after the close does nothing, and one running waits until it ended. A second call releases
     * nothing.
     * <p>
     * A close issued inside a callback whose thread holds a lock of the clone, a {@link SaveStep} (under the shared
     * maintenance lock and the transport lock of its save) or an {@link AnchorProvider} call (under the anchoring lock
     * of its due check), is refused, since it would wait for a due check that waits for the callback's lock in turn,
     * or release the repository under the running due check. The refusal does not wait and returns normally: the
     * closed flag is not set, the clone is not released, the writer stays usable, and one warning is logged
     * ({@code GIT_STORE-114}) with the alias. The caller closes the writer again after the callback returned. An index
     * refresh and a {@link CommitListener} run after the operation released every lock, so a close from them closes
     * the writer as a close from outside every callback does.
     * <p>
     * The close waits for no save, finalize, draft write or draft expiry. A save or finalize that sleeps in the pause
     * between two attempts after a lost lease (bounded as GDR-STORE-3 states) reads the closed flag when the pause ends
     * and ends as {@link de.cuioss.git.document.core.GitOutcome#REJECTED} with the detail
     * {@code <reference>: lease refused, writer closed during the retry pause}, without touching the released clone. An
     * operation that is running while the close releases the clone may fail on it; the caller closes the writer after
     * its operations returned.
     */
    @Override
    public void close() {
        clone.close();
    }

    /**
     * Renders the alias only.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "StoreWriter[alias=" + alias() + "]";
    }
}
