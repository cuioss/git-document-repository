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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;


import de.cuioss.git.document.core.BlobStreams;
import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * The uploads of one opened clone (GDR-STORE-27): binary content streamed from the caller into the clone's object
 * database and kept there by a local-only upload reference until a draft or save consumes it.
 * <p>
 * An upload runs under the shared side of the maintenance lock ({@link RepositoryGuard#shared}), so no draft expiry
 * collects between the write of the blob and the creation of its reference. The blob is written by
 * {@link BlobStreams#write} of {@code git-core}, as a pack of one object generated from the caller's stream, never
 * held whole in memory; then {@code refs/uploads/<ulid>} ({@link StoreReferences#UPLOADS}) is created pointing at it, by
 * a {@link RefUpdate} expecting the reference absent, without a reflog. The ULID is made from the writer's
 * {@link Clock}, so the name carries the upload time, which a reference to a blob has nowhere else, and is unique per
 * upload. The handle returned, a {@link BinaryRef}, names this instance as its issuer.
 * <p>
 * <b>Limits and checks.</b> Every upload and every open is bounded by the configured limit
 * ({@code store.binaries.max-size}, {@link StoreConfiguration.Binaries}); a caller's limit, such as that of a kind of
 * document or a use, lowers it for one upload and never raises it ({@link #effectiveLimit}). The declared length is
 * checked against the limit before a byte is read. A {@link BinaryCheck} sees every piece of the content as it is read.
 * Without a transform the write reads the content, and the check decides once the blob is stored; a refusal creates no
 * reference. A {@link BinaryCheck.Transform} works on the whole content in memory: the content is read whole, the check
 * decides before the transform runs and before anything is stored, and a refusal writes nothing. An upload with a
 * transform is therefore bounded by {@link BinaryCheck#TRANSFORM_LIMIT_BYTES} as well, for the content it reads and the
 * content it stores.
 * <p>
 * A draft or save resolves the handles it is given by {@link #resolve}: a handle another writer issued, one another
 * running draft or save holds, or one whose reference is gone because a draft or save consumed it or the expiry deleted
 * it, is {@link StoreOutcome#MALFORMED} with a fixed detail naming the field ({@value #FOREIGN}, {@value #IN_USE},
 * {@value #CONSUMED}). A draft or save holds its handles in {@link Claims} from the moment it resolves them until it
 * ends, so two concurrent calls never consume one handle. Each resolved handle becomes a
 * {@link GitTreeEdit.PutBlob} of a regular file by the blob id, so the commit references the uploaded blob without
 * reading it. After the commit that references the blob is written, the consumer deletes the reference by
 * {@link #delete}, expecting the blob, and records the handle as consumed in this instance before its claim is
 * released, so the handle is spent whether or not the reference goes; a delete that fails leaves the reference to the
 * draft expiry, which deletes every upload reference whose ULID time lies at or before its cutoff
 * ({@link #deleteStale}). A save whose push ended as the passed-on {@link GitOutcome#FAILED} or
 * {@link GitOutcome#UNREACHABLE} may have been published without an acknowledgment: it records its handles as spent
 * too, but keeps their references ({@link #retire}). A push
 * refused with {@link GitOutcome#LEASE_REFUSED} or {@link GitOutcome#REJECTED} published nothing and leaves its
 * handles usable.
 * <p>
 * <b>Reference updates without reading the blob.</b> JGit 8.0.0 {@code RefUpdate.update} and {@code RefUpdate.delete}
 * parse the old and the new object with {@code RevWalk.parseAny} ({@code safeParseOld}, {@code safeParseNew}), which
 * opens the object ({@code ObjectReader.open}); a packed whole blob below the process-wide stream-file threshold is
 * loaded into memory that way. Every update here therefore runs on a {@link RevWalk} in whose pool the blob was looked
 * up first ({@code RevWalk.lookupBlob}): {@code parseAny} finds it there and only asks the object database whether it
 * holds the object ({@code RevBlob.parseHeaders}, {@code ObjectReader.has}), reading none of its content.
 * <p>
 * <b>Delta search per clone.</b> {@link #boundDeltaSearch} sets {@code core.bigFileThreshold} of the clone's
 * configuration to {@value #DELTA_BOUND_BYTES} bytes and saves it in the clone's own configuration file, never in a
 * process-wide setting. JGit 8.0.0 reads it from the repository's configuration in both places that search deltas: a
 * push builds its pack with {@code Transport.getPackConfig()}, which is {@code new PackConfig(local)}
 * ({@code BasePackPushConnection.writePack}), and the collection of the draft expiry with the {@code PackConfig} that
 * {@code GarbageCollectCommand} creates from the repository ({@code new PackConfig(repo)}, passed to
 * {@code GC.setPackConfig}); {@code PackConfig.fromConfig} reads {@code core.bigFileThreshold}. A blob above it is
 * never a candidate of a new delta this clone searches, so neither the push nor the collection loads it for a delta
 * search. The bound does not promise whole-blob storage: JGit 8.0.0 {@code PackWriter} reuses an existing delta
 * ({@code PackConfig.isReuseDeltas}, on by default), so a fetched blob stored as a delta can stay one after a repack.
 * The push of {@code git-core} opens its own repository on the git directory, which reads the saved file, and a
 * {@code FileRepository} reloads its configuration when the file changed, so both see the bound.
 * <p>
 * A detail names a field or a reference prefix, never content, a path, a reference name or an id (GDR-NFR-3).
 */
final class Uploads {

    private static final CuiLogger LOGGER = new CuiLogger(Uploads.class);

    /**
     * The largest blob the delta search of the clone considers, 1 MiB, the transform bound of a binary: a larger blob is
     * never a candidate of a new delta in a push or a collection of the clone; an existing delta may be reused.
     */
    static final int DELTA_BOUND_BYTES = BinaryCheck.TRANSFORM_LIMIT_BYTES;

    /** The detail of an upload its check refused. */
    static final String REFUSED_BY_CHECK = "content: refused by the check";

    /** The detail of a transformed content above the limit of its upload or the transform bound. */
    static final String TRANSFORMED_TOO_LARGE = "content: transformed larger than the limit";

    /** The detail of a declared length above the limit of an upload with a transform. */
    static final String LENGTH_TOO_LARGE = "length: larger than the limit";

    /** The detail of a negative declared length. */
    static final String LENGTH_NEGATIVE = "length: negative";

    /** The detail of a stream that ends before the declared length. */
    static final String STREAM_SHORT = "stream: shorter than the declared length";

    /** The detail of a stream that holds more than the declared length. */
    static final String STREAM_LONG = "stream: longer than the declared length";

    /** The detail of a handle another writer issued. */
    static final String FOREIGN = "binaries: not an upload of this writer";

    /** The detail of a handle whose upload a draft or save consumed, or the expiry deleted. */
    static final String CONSUMED = "binaries: the upload was consumed";

    /** The detail of a handle another running draft or save holds. */
    static final String IN_USE = "binaries: the upload is used by another call";

    /** The detail of a path a save step names both by an edit and by a binary. */
    static final String PATH_TWICE = "binaries: a path is also named by an edit";

    /** The detail of a put by blob id among a caller's edits. */
    static final String RAW_BLOB = "edits: a put by blob id is not accepted";

    private final String alias;
    private final Repository repository;
    private final RepositoryGuard guard;
    private final Clock clock;
    private final long limit;
    private final Set<String> claimed = ConcurrentHashMap.newKeySet();
    /**
     * The handles a draft or save consumed whose upload reference was not confirmed deleted, and those of a save whose
     * push may have been published without being acknowledged ({@link #retire}).
     */
    private final Set<String> spent = ConcurrentHashMap.newKeySet();

    /**
     * Creates the uploads of a clone.
     *
     * @param alias      the alias of the repository, which the debug records name
     * @param repository the bare clone
     * @param guard      the in-process coordination of the clone
     * @param clock      the clock of the writer, the time of every upload reference
     * @param limit      the configured limit of every upload and open, in bytes ({@code store.binaries.max-size})
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if {@code limit} is less than 1
     */
    Uploads(String alias, Repository repository, RepositoryGuard guard, Clock clock, long limit) {
        this.alias = Objects.requireNonNull(alias, "alias");
        this.repository = Objects.requireNonNull(repository, "repository");
        this.guard = Objects.requireNonNull(guard, "guard");
        this.clock = Objects.requireNonNull(clock, "clock");
        if (limit < 1) {
            throw new IllegalArgumentException("limit must be positive");
        }
        this.limit = limit;
    }

    /**
     * Returns the configured limit of every upload and open, in bytes.
     *
     * @return the limit ({@code store.binaries.max-size})
     */
    long limit() {
        return limit;
    }

    /**
     * The limit of an upload: the configured limit, lowered by the caller's limit and never raised by it.
     *
     * @param lower the caller's limit
     * @return the smaller of the configured limit and {@code lower}
     * @throws IllegalArgumentException if {@code lower} is negative
     */
    long effectiveLimit(long lower) {
        if (lower < 0) {
            throw new IllegalArgumentException("limit must not be negative");
        }
        return Math.min(limit, lower);
    }

    /**
     * An upload a draft or save consumed: its reference and the blob it must still point at to be deleted.
     *
     * @param refName the upload reference
     * @param blob    the blob
     */
    record Consumed(String refName, ObjectId blob) {

        /**
         * Checks the components.
         *
         * @param refName the upload reference
         * @param blob    the blob
         * @throws NullPointerException if a component is {@code null}
         */
        Consumed {
            Objects.requireNonNull(refName, "refName");
            Objects.requireNonNull(blob, "blob");
        }

        /**
         * Returns the id of the handle, the ULID of the upload reference.
         *
         * @return the id
         */
        String id() {
            return refName.substring(StoreReferences.UPLOADS.length());
        }
    }

    /**
     * The handles of a draft or save, resolved: one put by blob id per path, and the uploads they consume.
     *
     * @param puts     the puts, regular files
     * @param consumed the consumed uploads
     */
    record Resolved(List<GitTreeEdit> puts, List<Consumed> consumed) {

        /**
         * Copies the components.
         *
         * @param puts     the puts
         * @param consumed the consumed uploads
         * @throws NullPointerException if a component or an element is {@code null}
         */
        Resolved {
            puts = List.copyOf(puts);
            consumed = List.copyOf(consumed);
        }
    }

    /**
     * Uploads content of a declared length, streamed through a check.
     * <p>
     * The limit of the upload is the configured one lowered by {@code lowerLimit} ({@link #effectiveLimit}); the
     * declared length is checked against it by {@link BlobStreams#write} before a byte is read. Every piece of the
     * content the write reads is handed to the check first ({@link CheckedStream}), and the check decides once the blob
     * is stored; a refusal creates no upload reference, so the blob is left to the next collection of the draft expiry.
     * <p>
     * The stream of the caller is read under the shared side of the maintenance lock, so the draft expiry, which never
     * waits for the exclusive side, is a conflict for as long as the caller takes to send the content
     * ({@link RepositoryGuard#exclusive}).
     *
     * @param content    the content, read up to one byte past the declared length and never closed
     * @param length     the length the caller declares
     * @param lowerLimit the caller's limit, which lowers the configured one and never raises it
     * @param check      the check of the use
     * @return {@link StoreOutcome#OK} with the handle; {@link StoreOutcome#MALFORMED} with {@value #REFUSED_BY_CHECK}
     *         for a content the check refused, nothing referenced; the passed-on {@link GitOutcome#REFUSED_BY_POLICY}
     *         of {@link BlobStreams#write} for a length that is negative or above the limit, or a stream that is
     *         shorter or longer than declared, nothing referenced; the passed-on {@link GitOutcome#FAILED} for an I/O
     *         failure of the stream, the object database or the reference, naming the class of the exception
     * @throws NullPointerException     if {@code content} or {@code check} is {@code null}
     * @throws IllegalArgumentException if {@code lowerLimit} is negative, or the writer's clock lies outside the range
     *                                  of a ULID; an exception of the check propagates unchanged
     */
    StoreResult<BinaryRef> upload(InputStream content, long length, long lowerLimit, BinaryCheck check) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(check, "check");
        long effective = effectiveLimit(lowerLimit);
        return guard.shared(() -> {
            GitResult<String> written = new BlobStreams().write(repository, new CheckedStream(content, check), length,
                    effective);
            if (!written.isOk()) {
                return StoreResult.passOn(written);
            }
            if (!check.accepted()) {
                return StoreResult.of(StoreOutcome.MALFORMED, REFUSED_BY_CHECK);
            }
            return reference(Objects.requireNonNull(written.value()), length);
        });
    }

    /**
     * Uploads content of a declared length, changed in memory by a transform before it is stored.
     * <p>
     * The limit of the upload is the configured one lowered by {@code lowerLimit} and by the transform bound
     * {@link BinaryCheck#TRANSFORM_LIMIT_BYTES}; a declared length above it is refused before a byte is read. The
     * content is read whole, each piece handed to the check, then the check decides, then the transform changes it;
     * a transformed content above the limit is refused, and only an accepted and transformed content is written.
     *
     * @param content    the content, read up to one byte past the declared length and never closed
     * @param length     the length the caller declares
     * @param lowerLimit the caller's limit, which lowers the configured one and never raises it
     * @param check      the check of the use, which sees the content as uploaded
     * @param transform  the transform of the use
     * @return {@link StoreOutcome#OK} with the handle; {@link StoreOutcome#MALFORMED} with {@value #REFUSED_BY_CHECK}
     *         for a content the check refused; the passed-on {@link GitOutcome#REFUSED_BY_POLICY} for a length that is
     *         negative ({@value #LENGTH_NEGATIVE}) or above the limit ({@value #LENGTH_TOO_LARGE}), a stream that is
     *         shorter ({@value #STREAM_SHORT}) or longer ({@value #STREAM_LONG}) than declared, or a transformed
     *         content above the limit ({@value #TRANSFORMED_TOO_LARGE}); in each case nothing written or referenced;
     *         the passed-on {@link GitOutcome#FAILED} for an I/O failure, naming the class of the exception
     * @throws NullPointerException     if {@code content}, {@code check}, {@code transform} or the transformed
     *                                  content is {@code null}
     * @throws IllegalArgumentException if {@code lowerLimit} is negative, or the writer's clock lies outside the range
     *                                  of a ULID; an exception of the check or the transform propagates unchanged
     */
    StoreResult<BinaryRef> upload(InputStream content, long length, long lowerLimit, BinaryCheck check,
            BinaryCheck.Transform transform) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(check, "check");
        Objects.requireNonNull(transform, "transform");
        long effective = Math.min(effectiveLimit(lowerLimit), BinaryCheck.TRANSFORM_LIMIT_BYTES);
        if (length < 0) {
            return refused(LENGTH_NEGATIVE);
        }
        if (length > effective) {
            return refused(LENGTH_TOO_LARGE);
        }
        byte[] original;
        try {
            var checked = new CheckedStream(content, check);
            // the length is at most the transform bound of 1 MiB, so it fits an int
            original = checked.readNBytes((int) length);
            if (original.length < length) {
                return refused(STREAM_SHORT);
            }
            if (content.read() != -1) {
                return refused(STREAM_LONG);
            }
        } catch (IOException e) {
            return StoreResult.passOn(failure(e));
        }
        if (!check.accepted()) {
            return StoreResult.of(StoreOutcome.MALFORMED, REFUSED_BY_CHECK);
        }
        byte[] transformed = Objects.requireNonNull(transform.apply(original), "transformed");
        if (transformed.length > effective) {
            return refused(TRANSFORMED_TOO_LARGE);
        }
        return guard.shared(() -> {
            GitResult<String> written = new BlobStreams().write(repository, new ByteArrayInputStream(transformed),
                    transformed.length, effective);
            if (!written.isOk()) {
                return StoreResult.passOn(written);
            }
            return reference(Objects.requireNonNull(written.value()), transformed.length);
        });
    }

    /** The refusal of an upload by policy, nothing written. */
    private static StoreResult<BinaryRef> refused(String detail) {
        return StoreResult.passOn(GitResult.of(GitOutcome.REFUSED_BY_POLICY, detail));
    }

    /**
     * Creates the upload reference of a written blob; the caller holds the shared side of the maintenance lock.
     *
     * @param blobId the full id of the blob
     * @param length the length of the blob
     * @return the handle, or the passed-on {@link GitOutcome#FAILED} of the reference
     */
    private StoreResult<BinaryRef> reference(String blobId, long length) {
        ObjectId blob = ObjectId.fromString(blobId);
        String id = Ulid.next(clock.instant());
        try {
            RefUpdate.Result result = create(StoreReferences.UPLOADS + id, blob);
            if (result != RefUpdate.Result.NEW) {
                // a fresh ULID of 80 random bits names no existing reference; anything else is a failure
                return StoreResult.passOn(GitResult.of(GitOutcome.FAILED, StoreReferences.UPLOADS + ": " + result));
            }
        } catch (IOException e) {
            return StoreResult.passOn(failure(e));
        }
        return StoreResult.ok(new BinaryRef(this, id, length));
    }

    /**
     * The caller's stream as the write reads it, every piece read handed to the check of the upload first. The stream
     * is never closed through this wrapper: the caller closes it. A skip of {@link InputStream} reads, so the check
     * sees skipped bytes as well.
     */
    static final class CheckedStream extends InputStream {

        private final InputStream content;
        private final BinaryCheck check;

        /**
         * Wraps a stream.
         *
         * @param content the caller's stream
         * @param check   the check that sees every piece read
         */
        CheckedStream(InputStream content, BinaryCheck check) {
            this.content = content;
            this.check = check;
        }

        @Override
        public int read() throws IOException {
            int value = content.read();
            if (value >= 0) {
                check.update(new byte[]{(byte) value}, 0, 1);
            }
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int count = content.read(buffer, offset, length);
            if (count > 0) {
                check.update(buffer, offset, count);
            }
            return count;
        }
    }

    /**
     * Returns the handles one draft or save holds, none yet. The caller closes it when the draft or save ends.
     *
     * @return the claims of one call
     */
    Claims claims() {
        return new Claims();
    }

    /**
     * The handles one draft or save holds, so no other call consumes them meanwhile. A call may claim a handle it holds
     * again, such as a save step on a later attempt; {@link #close} releases all of them. Used by one thread.
     */
    final class Claims implements AutoCloseable {

        private final Set<String> held = new HashSet<>();

        private boolean claim(String id) {
            return held.contains(id) || claimed.add(id) && held.add(id);
        }

        @Override
        public void close() {
            claimed.removeAll(held);
            held.clear();
        }
    }

    /**
     * Resolves the handles of a draft or save to puts by blob id, regular files, after checking that this writer
     * issued each one, that no other running call holds it and that its upload reference still exists. Nothing is
     * written.
     *
     * @param binaries the handle per path
     * @param claims   the claims of the calling draft or save, which hold every resolved handle until closed
     * @return {@link StoreOutcome#OK} with the puts and the uploads they consume; {@link StoreOutcome#MALFORMED} with
     *         {@value #FOREIGN} for a handle of another writer, {@value #IN_USE} for one another call holds or
     *         {@value #CONSUMED} for one whose reference is gone; the passed-on {@link GitOutcome#FAILED} for an I/O
     *         failure reading a reference
     * @throws NullPointerException if {@code binaries}, a path, a handle or {@code claims} is {@code null}
     */
    StoreResult<Resolved> resolve(Map<String, BinaryRef> binaries, Claims claims) {
        Objects.requireNonNull(binaries, "binaries");
        Objects.requireNonNull(claims, "claims");
        List<GitTreeEdit> puts = new ArrayList<>(binaries.size());
        List<Consumed> consumed = new ArrayList<>(binaries.size());
        for (Map.Entry<String, BinaryRef> binary : binaries.entrySet()) {
            String path = Objects.requireNonNull(binary.getKey(), "path");
            BinaryRef handle = Objects.requireNonNull(binary.getValue(), "binary");
            if (!handle.issuedBy(this)) {
                return StoreResult.of(StoreOutcome.MALFORMED, FOREIGN);
            }
            // claimed before the reference is read, so a call that claims it next finds the reference deleted
            if (!claims.claim(handle.id())) {
                return StoreResult.of(StoreOutcome.MALFORMED, IN_USE);
            }
            // consumed by an earlier call, whether or not its reference could be deleted
            if (spent.contains(handle.id())) {
                return StoreResult.of(StoreOutcome.MALFORMED, CONSUMED);
            }
            String refName = StoreReferences.UPLOADS + handle.id();
            @Nullable Ref ref;
            try {
                ref = RepositoryReader.reference(repository, refName).orElse(null);
            } catch (IOException e) {
                return StoreResult.passOn(failure(e));
            }
            @Nullable ObjectId blob = ref == null ? null : ref.getObjectId();
            if (blob == null) {
                return StoreResult.of(StoreOutcome.MALFORMED, CONSUMED);
            }
            puts.add(new GitTreeEdit.PutBlob(path, blob.name()));
            consumed.add(new Consumed(refName, blob));
        }
        return StoreResult.ok(new Resolved(puts, consumed));
    }

    /**
     * Refuses a put by blob id among a caller's edits: the store references a blob by id only for its own uploads.
     *
     * @param edits the caller's edits
     * @return {@code true} if an edit is a {@link GitTreeEdit.PutBlob}
     * @throws NullPointerException if {@code edits} or an edit is {@code null}
     */
    static boolean holdsRawBlob(List<GitTreeEdit> edits) {
        return edits.stream().anyMatch(GitTreeEdit.PutBlob.class::isInstance);
    }

    /**
     * Records uploads as consumed and deletes their references, each expecting its blob, after the commit that
     * references the blob was written, or a save settled without one. The caller still holds the handles in its
     * {@link Claims}. The consumption is recorded in this instance first, independently of the references: a later
     * {@link #resolve} of such a handle is {@link StoreOutcome#MALFORMED} with {@value #CONSUMED} even when its
     * reference survives. A reference that moved or is gone is left as it is; a failure is logged by its class only and
     * leaves the reference to the draft expiry. A handle whose reference was deleted is dropped from the record, as its
     * absent reference marks it consumed.
     *
     * @param consumed the consumed uploads
     * @throws NullPointerException if {@code consumed} or an element is {@code null}
     */
    void delete(List<Consumed> consumed) {
        consumed.forEach(upload -> spent.add(upload.id()));
        for (Consumed upload : consumed) {
            try {
                RefUpdate.Result result = delete(repository, upload.refName(), upload.blob());
                if (result == RefUpdate.Result.FORCED) {
                    spent.remove(upload.id());
                } else {
                    LOGGER.debug("A consumed upload reference in %s was not deleted: %s", alias, result);
                }
            } catch (IOException e) {
                LOGGER.debug("A consumed upload reference in %s was not deleted: %s", alias,
                        e.getClass().getSimpleName());
            }
        }
    }

    /**
     * Records uploads as spent without deleting their references, after a save whose push ended as the passed-on
     * {@link GitOutcome#FAILED} or {@link GitOutcome#UNREACHABLE}: the remote may hold the commit that references the
     * blobs although the save reports no commit. A later {@link #resolve} of such a handle on this instance is {@link StoreOutcome#MALFORMED} with
     * {@value #CONSUMED}, as for a consumed one; a reopened writer refuses it with {@value #FOREIGN}, so reopening
     * never makes it usable again. The references stay, so no blob is
     * lost; the draft expiry deletes them by their ULID time ({@link #deleteStale}). The caller still holds the handles
     * in its {@link Claims}.
     *
     * @param retired the uploads of the save
     * @throws NullPointerException if {@code retired} or an element is {@code null}
     */
    void retire(List<Consumed> retired) {
        retired.forEach(upload -> spent.add(upload.id()));
    }

    /**
     * Returns the count of the handles recorded as spent whose reference was not confirmed deleted: consumed handles
     * whose delete failed and retired handles. The draft expiry lowers it for every reference it deletes.
     *
     * @return the count of the recorded handles
     */
    int spentCount() {
        return spent.size();
    }

    /**
     * The count of the stale upload references a draft expiry deleted, and of those it left because they stayed locked.
     *
     * @param deleted the deleted references
     * @param locked  the references that still pointed at their blob but stayed locked by another process
     */
    record Stale(int deleted, int locked) {
    }

    /**
     * Deletes every upload reference of the clone whose ULID time lies at or before a cutoff, each expecting the blob it
     * was read at; the caller holds the exclusive side of the maintenance lock, so no upload or consumer runs meanwhile.
     * A reference below {@link StoreReferences#UPLOADS} whose name is no ULID was not written by this class and is left
     * as it is.
     * <p>
     * A handle whose reference is deleted here is dropped from the handles recorded as spent: its absent reference
     * marks it consumed, so a later {@link #resolve} of it stays {@link StoreOutcome#MALFORMED} with
     * {@value #CONSUMED}. A handle whose reference stays, younger than the cutoff, moved or locked, keeps its record,
     * which refuses it before its reference is read.
     * <p>
     * JGit 8.0.0.202612020050-r {@code RefUpdate.delete} answers {@code LOCK_FAILURE} both for a reference that no
     * longer holds the expected blob and for one another process holds locked on the same clone. The reference is read
     * again to tell them apart: one that moved or is gone is skipped, as the consumer that moved it owns it; one that
     * still holds the blob is tried once more and, still locked, counted in {@link Stale#locked()}, the rest of the
     * references deleted all the same. The caller reports a non-zero count as cleanup that is incomplete.
     *
     * @param cutoff the cutoff
     * @return the deleted references and those that stayed locked
     * @throws NullPointerException if {@code cutoff} is {@code null}
     * @throws IOException          if the references cannot be listed or read, or one cannot be deleted for an I/O
     *                              failure
     */
    Stale deleteStale(Instant cutoff) throws IOException {
        Objects.requireNonNull(cutoff, "cutoff");
        int deleted = 0;
        int locked = 0;
        for (Ref ref : RepositoryReader.references(repository, StoreReferences.UPLOADS)) {
            String id = ref.getName().substring(StoreReferences.UPLOADS.length());
            @Nullable ObjectId blob = ref.getObjectId();
            if (blob == null || !Ulid.isValid(id) || Ulid.time(id).isAfter(cutoff)) {
                continue;
            }
            switch (deleteStaleOnce(repository, ref.getName(), blob)) {
                case DELETED -> {
                    deleted++;
                    spent.remove(id);
                }
                case LOCKED -> locked++;
                case MOVED -> LOGGER.debug("A stale upload reference moved meanwhile and is left as it is");
            }
        }
        return new Stale(deleted, locked);
    }

    /** What became of a stale upload reference. */
    private enum StaleDelete {
        DELETED, MOVED, LOCKED
    }

    /**
     * Deletes a stale upload reference expecting its blob, trying once more when it still holds the blob after a
     * {@code LOCK_FAILURE}.
     */
    private static StaleDelete deleteStaleOnce(Repository repository, String refName, ObjectId blob)
            throws IOException {
        for (int attempt = 1; attempt <= 2; attempt++) {
            RefUpdate.Result result = delete(repository, refName, blob);
            if (result == RefUpdate.Result.FORCED) {
                return StaleDelete.DELETED;
            }
            if (result == RefUpdate.Result.IO_FAILURE) {
                throw new IOException("upload reference: " + result);
            }
            @Nullable Ref now = RepositoryReader.reference(repository, refName).orElse(null);
            if (now == null || !blob.equals(now.getObjectId())) {
                return StaleDelete.MOVED;
            }
        }
        return StaleDelete.LOCKED;
    }

    /**
     * Sets {@code core.bigFileThreshold} of the clone to {@value #DELTA_BOUND_BYTES} and saves it in the clone's
     * configuration file, unless the clone's own configuration holds that value already; see the class description for
     * where JGit 8.0.0 reads it.
     * <p>
     * Only the clone's own configuration counts (checked against JGit 8.0.0.202612020050-r: {@code Config.getNames}
     * with {@code recursive} false lists the names of the file itself, not those of the user or system configuration it
     * inherits). An equal value inherited from a base configuration is therefore pinned in the clone, so a later change
     * of the base does not change the clone. A value of the clone that {@code Config.getInt} cannot parse, such as
     * {@code oops} or one beyond an {@code int}, raises an {@link IllegalArgumentException} there and is replaced like
     * any other value.
     *
     * @param repository the bare clone
     * @throws IOException if the configuration cannot be saved
     */
    static void boundDeltaSearch(Repository repository) throws IOException {
        StoredConfig config = repository.getConfig();
        if (ownsDeltaBound(config)) {
            return;
        }
        config.setInt(ConfigConstants.CONFIG_CORE_SECTION, null, ConfigConstants.CONFIG_KEY_BIGFILE_THRESHOLD,
                DELTA_BOUND_BYTES);
        config.save();
    }

    /**
     * Whether the clone's own configuration sets {@code core.bigFileThreshold} to {@value #DELTA_BOUND_BYTES}: not when
     * it sets none, inherits one, or sets one that is no valid number.
     */
    private static boolean ownsDeltaBound(StoredConfig config) {
        if (!config.getNames(ConfigConstants.CONFIG_CORE_SECTION, null, false)
                .contains(ConfigConstants.CONFIG_KEY_BIGFILE_THRESHOLD)) {
            return false;
        }
        try {
            // the clone's own value overrides an inherited one, so the effective value is the clone's
            return config.getInt(ConfigConstants.CONFIG_CORE_SECTION, ConfigConstants.CONFIG_KEY_BIGFILE_THRESHOLD,
                    -1) == DELTA_BOUND_BYTES;
        } catch (IllegalArgumentException _) {
            return false;
        }
    }

    /** Creates a reference to a blob, expecting it absent, on a walk that reads no blob content. */
    private RefUpdate.Result create(String refName, ObjectId blob) throws IOException {
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            walk.lookupBlob(blob);
            RefUpdate update = repository.updateRef(refName);
            update.setExpectedOldObjectId(ObjectId.zeroId());
            update.setNewObjectId(blob);
            update.disableRefLog();
            return update.update(walk);
        }
    }

    /** Deletes a reference expecting a blob, on a walk that reads no blob content. */
    private static RefUpdate.Result delete(Repository repository, String refName, ObjectId blob) throws IOException {
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            walk.lookupBlob(blob);
            RefUpdate update = repository.updateRef(refName);
            update.setExpectedOldObjectId(blob);
            update.setForceUpdate(true);
            update.disableRefLog();
            return update.delete(walk);
        }
    }

    /** The failure of an I/O error: the prefix of the upload references and the class of the error, never its message. */
    private GitResult<BinaryRef> failure(IOException e) {
        String type = e.getClass().getSimpleName();
        LOGGER.debug("I/O failure on an upload reference in %s: %s", alias, type);
        return GitResult.of(GitOutcome.FAILED, StoreReferences.UPLOADS + ": " + type);
    }
}
