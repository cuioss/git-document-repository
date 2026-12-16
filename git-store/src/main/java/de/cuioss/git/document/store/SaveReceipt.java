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

import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.GitIdentity;
import org.jspecify.annotations.Nullable;

/**
 * What a save or a finalize wrote, recorded for its caller before the written references are emitted to the indexes
 * and the listeners (GDR-STORE-10).
 * <p>
 * An exception of an {@link IndexContributor} or a {@link CommitListener} called after a save or a finalize pushed
 * propagates in place of the result of the call, so the caller would not learn what was written. A caller that needs
 * to know creates one receipt per call and passes it to the form of
 * {@link StoreWriter#save(Caller, Attestation, DocumentKey, java.util.Map, String, SaveReceipt) save} or
 * {@link StoreWriter#finalizeVersion(Caller, Attestation, DocumentKey, SaveReceipt) finalizeVersion} that takes one.
 * The store fills it on the calling thread before the emission, so the receipt holds what was written whether the call
 * returns its result or throws:
 * <ul>
 * <li>{@link #key()}: the document or entry of the call, recorded once the author's pseudonym was resolved and the
 * attestation's trailers were read and checked, before anything is read from or written to the clone, so a call that
 * ends before, by a non-success or an exception of the directory or the attestation, records none; a component above
 * the store replaces it with the key under which the write is found from then on, as {@code git-forms} does with the
 * running number a save allocated to a new entry (GDR-FORMS-9).</li>
 * <li>{@link #commitId()}: the commit the last write of the call left its branch at: the save commit, or the tip of the
 * target branch for a save that wrote no commit (GDR-STORE-3); for a finalize, the version commit on {@code main},
 * also of an {@link StoreOutcome#INCOMPLETE} finalize whose version reference was not pushed.</li>
 * <li>{@link #version()}: the {@link Version} of a complete finalize (GDR-STORE-6).</li>
 * </ul>
 * A read accessor is empty for what the call did not write: a save that conflicts or is not saved records no commit,
 * and a finalize that reached no version commit on {@code main} records neither a commit nor a version. A finalize that
 * only creates and pushes the missing version reference of a version commit already merged onto {@code main}, as the
 * repeat of an {@link StoreOutcome#INCOMPLETE} finalize does, records that version commit once it found it on
 * {@code main}, before it compares the saved commit with the version and before it creates the local reference and pushes
 * it, so it holds it also when that comparison fails to read a tree, the local reference is not created or the reference
 * push fails, with no version. Several calls may share a receipt one after the other, a save and the finalize of what it
 * saved: every save and finalize empties the receipt first ({@link #clear()}), before it checks its other arguments,
 * so the receipt then holds what the last of them recorded and nothing of an earlier call, also when that call
 * returns early or throws.
 * <p>
 * A receipt is confined to the thread of its call: it is neither synchronised nor safe for concurrent writers, and two
 * calls that run at the same time, of the same key or not, each take their own receipt. The recording methods are
 * public so a component above the store records the key it allocates; an application only reads.
 * <p>
 * {@link #toString()} renders object ids, the key and the number of a version only, never a path, a content or a
 * pseudonym (GDR-NFR-3).
 *
 * @since 0.1
 */
public final class SaveReceipt {

    private @Nullable DocumentKey key;
    private @Nullable String commitId;
    private @Nullable Version version;

    /**
     * Creates an empty receipt, for one call.
     */
    public SaveReceipt() {
        // filled by the call it is passed to
    }

    /**
     * Returns the document or entry the receipt was last recorded for.
     *
     * @return the key, or empty when the call ended before its key was recorded
     */
    public Optional<DocumentKey> key() {
        return Optional.ofNullable(key);
    }

    /**
     * Returns the full id of the commit the last write of the call left its branch at.
     *
     * @return the commit id, or empty when no write of the call reached its branch
     */
    public Optional<String> commitId() {
        return Optional.ofNullable(commitId);
    }

    /**
     * Returns the version a complete finalize created or completed.
     *
     * @return the version, or empty when no finalize of the call completed
     */
    public Optional<Version> version() {
        return Optional.ofNullable(version);
    }

    /**
     * Records the key of the document or entry, replacing a key recorded before.
     *
     * @param key the key
     * @throws NullPointerException if {@code key} is {@code null}
     */
    public void recordKey(DocumentKey key) {
        this.key = Objects.requireNonNull(key, "key");
    }

    /**
     * Records the commit a write left its branch at, replacing a commit recorded before.
     *
     * @param commitId the full id of the commit, 40 lower-case hexadecimal digits
     * @throws NullPointerException     if {@code commitId} is {@code null}
     * @throws IllegalArgumentException if {@code commitId} is no full commit id
     */
    public void recordCommit(String commitId) {
        Objects.requireNonNull(commitId, "commitId");
        if (!GitIdentity.isFullCommitId(commitId)) {
            throw new IllegalArgumentException("commitId: not a full object id");
        }
        this.commitId = commitId;
    }

    /**
     * Records the version of a complete finalize and its version commit as the commit of the receipt, replacing what
     * was recorded before.
     *
     * @param version the version
     * @throws NullPointerException if {@code version} is {@code null}
     */
    public void recordVersion(Version version) {
        this.version = Objects.requireNonNull(version, "version");
        this.commitId = version.commitId();
    }

    /**
     * Empties the receipt: removes the key, the commit and the version. Every save and finalize of {@link StoreWriter}
     * that takes a receipt calls it first, before it checks its other arguments, so the receipt then holds only what
     * that call records.
     */
    public void clear() {
        key = null;
        commitId = null;
        version = null;
    }

    /**
     * Renders the key, the commit id and the number of the version only.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        @Nullable DocumentKey recordedKey = key;
        @Nullable Version recordedVersion = version;
        return "SaveReceipt[key=" + (recordedKey == null ? "none"
                : recordedKey.collection().name() + "/" + recordedKey.id()) + ", commitId="
                + (commitId == null ? "none" : commitId) + ", version="
                + (recordedVersion == null ? "none" : "v" + recordedVersion.number()) + "]";
    }
}
