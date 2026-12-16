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
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.core.BlobStreams;
import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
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
 * A draft or save resolves the handles it is given by {@link #resolve}: a handle another writer issued, or one whose
 * reference is gone because a draft or save consumed it or the expiry deleted it, is {@link StoreOutcome#MALFORMED}
 * with a fixed detail naming the field ({@value #FOREIGN}, {@value #CONSUMED}). Each resolved handle becomes a
 * {@link GitTreeEdit.PutBlob} of a regular file by the blob id, so the commit references the uploaded blob without
 * reading it. After the commit that references the blob is written, the consumer deletes the reference by
 * {@link #delete}, expecting the blob; a delete that fails leaves the reference to the draft expiry, which deletes every
 * upload reference whose ULID time lies at or before its cutoff ({@link #deleteStale}).
 * <p>
 * <b>Reference updates without reading the blob.</b> JGit 7.8.1 {@code RefUpdate.update} and {@code RefUpdate.delete}
 * parse the old and the new object with {@code RevWalk.parseAny} ({@code safeParseOld}, {@code safeParseNew}), which
 * opens the object ({@code ObjectReader.open}); a packed whole blob below the process-wide stream-file threshold is
 * loaded into memory that way. Every update here therefore runs on a {@link RevWalk} in whose pool the blob was looked
 * up first ({@code RevWalk.lookupBlob}): {@code parseAny} finds it there and only asks the object database whether it
 * holds the object ({@code RevBlob.parseHeaders}, {@code ObjectReader.has}), reading none of its content.
 * <p>
 * <b>Delta search per clone.</b> {@link #boundDeltaSearch} sets {@code core.bigFileThreshold} of the clone's
 * configuration to {@value #DELTA_BOUND_BYTES} bytes and saves it in the clone's own configuration file, never in a
 * process-wide setting. JGit 7.8.1 reads it from the repository's configuration in both places that search deltas: a
 * push builds its pack with {@code Transport.getPackConfig()}, which is {@code new PackConfig(local)}
 * ({@code BasePackPushConnection.writePack}), and the collection of the draft expiry with the {@code PackConfig} that
 * {@code GarbageCollectCommand} creates from the repository ({@code new PackConfig(repo)}, passed to
 * {@code GC.setPackConfig}); {@code PackConfig.fromConfig} reads {@code core.bigFileThreshold}. A blob above it is
 * never a delta candidate, so neither the push nor the collection loads it for a delta search or stores it as a delta.
 * The push of {@code git-core} opens its own repository on the git directory, which reads the saved file, and a
 * {@code FileRepository} reloads its configuration when the file changed, so both see the bound.
 * <p>
 * A detail names a field or a reference prefix, never content, a path, a reference name or an id (GDR-NFR-3).
 */
final class Uploads {

    private static final CuiLogger LOGGER = new CuiLogger(Uploads.class);

    /**
     * The largest blob the delta search of the clone considers, 1 MiB, the transform bound of a binary: a larger blob is
     * never a delta candidate in a push or a collection of the clone.
     */
    static final int DELTA_BOUND_BYTES = 1024 * 1024;

    /** The largest upload, in bytes, until the configured limit of the binaries replaces it: 16 MiB. */
    static final long LIMIT_BYTES = ExplicitSave.BLOB_LIMIT;

    /** The detail of a handle another writer issued. */
    static final String FOREIGN = "binaries: not an upload of this writer";

    /** The detail of a handle whose upload a draft or save consumed, or the expiry deleted. */
    static final String CONSUMED = "binaries: the upload was consumed";

    /** The detail of a put by blob id among a caller's edits. */
    static final String RAW_BLOB = "edits: a put by blob id is not accepted";

    private final String alias;
    private final Repository repository;
    private final RepositoryGuard guard;
    private final Clock clock;

    /**
     * Creates the uploads of a clone.
     *
     * @param alias      the alias of the repository, which the debug records name
     * @param repository the bare clone
     * @param guard      the in-process coordination of the clone
     * @param clock      the clock of the writer, the time of every upload reference
     * @throws NullPointerException if an argument is {@code null}
     */
    Uploads(String alias, Repository repository, RepositoryGuard guard, Clock clock) {
        this.alias = Objects.requireNonNull(alias, "alias");
        this.repository = Objects.requireNonNull(repository, "repository");
        this.guard = Objects.requireNonNull(guard, "guard");
        this.clock = Objects.requireNonNull(clock, "clock");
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
    }

    /**
     * The handles of a draft or save, resolved: one put by blob id per path, and the uploads they consume.
     *
     * @param puts     the puts, regular files
     * @param consumed the consumed uploads
     */
    record Resolved(List<GitTreeEdit> puts, List<Consumed> consumed) {

        /** No handle. */
        static final Resolved NONE = new Resolved(List.of(), List.of());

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
     * Uploads content of a declared length.
     *
     * @param content the content, read up to one byte past the declared length and never closed
     * @param length  the length the caller declares
     * @param limit   the largest length accepted
     * @return {@link StoreOutcome#OK} with the handle; the passed-on {@link GitOutcome#REFUSED_BY_POLICY} of
     *         {@link BlobStreams#write} for a length that is negative or above the limit, or a stream that is shorter
     *         or longer than declared, nothing referenced; the passed-on {@link GitOutcome#FAILED} for an I/O failure
     *         of the stream, the object database or the reference, naming the class of the exception
     * @throws NullPointerException     if {@code content} is {@code null}
     * @throws IllegalArgumentException if {@code limit} is negative, or the writer's clock lies outside the range of a
     *                                  ULID
     */
    StoreResult<BinaryRef> upload(InputStream content, long length, long limit) {
        Objects.requireNonNull(content, "content");
        return guard.shared(() -> {
            GitResult<String> written = new BlobStreams().write(repository, content, length, limit);
            if (!written.isOk()) {
                return StoreResult.passOn(written);
            }
            ObjectId blob = ObjectId.fromString(Objects.requireNonNull(written.value()));
            String id = Ulid.next(clock.instant());
            try {
                RefUpdate.Result result = update(StoreReferences.UPLOADS + id, ObjectId.zeroId(), blob);
                if (result != RefUpdate.Result.NEW) {
                    // a fresh ULID of 80 random bits names no existing reference; anything else is a failure
                    return StoreResult.passOn(GitResult.of(GitOutcome.FAILED, StoreReferences.UPLOADS + ": " + result));
                }
            } catch (IOException e) {
                return StoreResult.passOn(failure(e));
            }
            return StoreResult.ok(new BinaryRef(this, id, length));
        });
    }

    /**
     * Resolves the handles of a draft or save to puts by blob id, regular files, after checking that this writer
     * issued each one and that its upload reference still exists. Nothing is written.
     *
     * @param binaries the handle per path
     * @return {@link StoreOutcome#OK} with the puts and the uploads they consume; {@link StoreOutcome#MALFORMED} with
     *         {@value #FOREIGN} for a handle of another writer or {@value #CONSUMED} for one whose reference is gone;
     *         the passed-on {@link GitOutcome#FAILED} for an I/O failure reading a reference
     * @throws NullPointerException if {@code binaries}, a path or a handle is {@code null}
     */
    StoreResult<Resolved> resolve(Map<String, BinaryRef> binaries) {
        Objects.requireNonNull(binaries, "binaries");
        if (binaries.isEmpty()) {
            return StoreResult.ok(Resolved.NONE);
        }
        List<GitTreeEdit> puts = new ArrayList<>(binaries.size());
        List<Consumed> consumed = new ArrayList<>(binaries.size());
        for (Map.Entry<String, BinaryRef> binary : binaries.entrySet()) {
            String path = Objects.requireNonNull(binary.getKey(), "path");
            BinaryRef handle = Objects.requireNonNull(binary.getValue(), "binary");
            if (!handle.issuedBy(this)) {
                return StoreResult.of(StoreOutcome.MALFORMED, FOREIGN);
            }
            String refName = StoreReferences.UPLOADS + handle.id();
            Ref ref;
            try {
                ref = repository.exactRef(refName);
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
     * Deletes the references of consumed uploads, each expecting its blob, after the commit that references the blob
     * was written. A reference that moved or is gone is left as it is; a failure is logged by its class only and leaves
     * the reference to the draft expiry.
     *
     * @param consumed the consumed uploads
     * @throws NullPointerException if {@code consumed} or an element is {@code null}
     */
    void delete(List<Consumed> consumed) {
        for (Consumed upload : consumed) {
            try {
                RefUpdate.Result result = delete(repository, upload.refName(), upload.blob());
                if (result != RefUpdate.Result.FORCED) {
                    LOGGER.debug("A consumed upload reference in %s was not deleted: %s", alias, result);
                }
            } catch (IOException e) {
                LOGGER.debug("A consumed upload reference in %s was not deleted: %s", alias,
                        e.getClass().getSimpleName());
            }
        }
    }

    /**
     * Deletes every upload reference whose ULID time lies at or before a cutoff, each expecting the blob it was read
     * at; the caller holds the exclusive side of the maintenance lock, so no upload or consumer runs meanwhile. A
     * reference below {@link StoreReferences#UPLOADS} whose name is no ULID was not written by this class and is left
     * as it is.
     *
     * @param repository the bare clone
     * @param cutoff     the cutoff
     * @return the number of deleted references
     * @throws IOException if the references cannot be listed or one cannot be deleted
     */
    static int deleteStale(Repository repository, Instant cutoff) throws IOException {
        int deleted = 0;
        for (Ref ref : repository.getRefDatabase().getRefsByPrefix(StoreReferences.UPLOADS)) {
            String id = ref.getName().substring(StoreReferences.UPLOADS.length());
            @Nullable ObjectId blob = ref.getObjectId();
            if (blob == null || !Ulid.isValid(id) || Ulid.time(id).isAfter(cutoff)) {
                continue;
            }
            RefUpdate.Result result = delete(repository, ref.getName(), blob);
            if (result == RefUpdate.Result.FORCED) {
                deleted++;
            } else if (result == RefUpdate.Result.IO_FAILURE) {
                throw new IOException("upload reference: " + result);
            }
        }
        return deleted;
    }

    /**
     * Sets {@code core.bigFileThreshold} of the clone to {@value #DELTA_BOUND_BYTES} and saves it in the clone's
     * configuration file, unless it holds that value already; see the class description for where JGit 7.8.1 reads it.
     *
     * @param repository the bare clone
     * @throws IOException if the configuration cannot be saved
     */
    static void boundDeltaSearch(Repository repository) throws IOException {
        StoredConfig config = repository.getConfig();
        if (config.getInt(ConfigConstants.CONFIG_CORE_SECTION, ConfigConstants.CONFIG_KEY_BIGFILE_THRESHOLD, -1)
                == DELTA_BOUND_BYTES) {
            return;
        }
        config.setInt(ConfigConstants.CONFIG_CORE_SECTION, null, ConfigConstants.CONFIG_KEY_BIGFILE_THRESHOLD,
                DELTA_BOUND_BYTES);
        config.save();
    }

    /** Creates or moves a reference to a blob, expecting its old id, on a walk that reads no blob content. */
    private RefUpdate.Result update(String refName, ObjectId expected, ObjectId blob) throws IOException {
        try (RevWalk walk = new RevWalk(repository)) {
            walk.lookupBlob(blob);
            RefUpdate update = repository.updateRef(refName);
            update.setExpectedOldObjectId(expected);
            update.setNewObjectId(blob);
            update.disableRefLog();
            return update.update(walk);
        }
    }

    /** Deletes a reference expecting a blob, on a walk that reads no blob content. */
    private static RefUpdate.Result delete(Repository repository, String refName, ObjectId blob) throws IOException {
        try (RevWalk walk = new RevWalk(repository)) {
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
