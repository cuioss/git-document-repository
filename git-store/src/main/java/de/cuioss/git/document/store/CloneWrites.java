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

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.core.GitTreeEdit;
import org.jspecify.annotations.Nullable;

/**
 * The writes of one opened clone ({@link StoreClone}): the drafts, their listing, the explicit save, the finalizing
 * and the draft expiry, over {@link DraftReferences}, {@link ExplicitSave}, {@link DocumentFinalization} and
 * {@link DraftExpiry}. A successful save and a complete or incomplete finalize hand one due check of the anchoring to
 * the schedules of the clone ({@link CloneSchedules#triggerDueCheck()}) once every lock of the operation was released.
 * The locks and their order are those {@link StoreWriter} documents; this class adds none.
 */
final class CloneWrites {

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
     */
    record Parts(DraftReferences drafts, ExplicitSave saves, DocumentFinalization finalizations, DraftExpiry expiry) {

        /**
         * Checks the parts.
         *
         * @param drafts        the drafts
         * @param saves         the explicit save
         * @param finalizations the finalizing
         * @param expiry        the draft expiry
         * @throws NullPointerException if a part is {@code null}
         */
        Parts {
            Objects.requireNonNull(drafts, "drafts");
            Objects.requireNonNull(saves, "saves");
            Objects.requireNonNull(finalizations, "finalizations");
            Objects.requireNonNull(expiry, "expiry");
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
     * lock; see {@link StoreWriter#draft}.
     */
    StoreResult<String> draft(Author author, DocumentKey key, List<GitTreeEdit> edits, String message) {
        return clone.guard().shared(() -> parts.drafts().write(author, key, edits, message));
    }

    /**
     * Writes a draft only where the author holds none, under the shared side of the maintenance lock; see
     * {@link StoreWriter#newDraft}.
     */
    StoreResult<String> newDraft(Author author, DocumentKey key, List<GitTreeEdit> edits, String message) {
        return clone.guard().shared(() -> parts.drafts().writeNew(author, key, edits, message));
    }

    /** Checks an attestation as {@link #save} checks it; see {@link StoreWriter#checkAttestation}. */
    StoreResult<Void> checkAttestation(Attestation attestation) {
        var checked = IdentityTrailers.read(attestation, requiredTrailers);
        return checked.isOk() ? new StoreResult<>(StoreOutcome.OK, null, null)
                : new StoreResult<>(checked.outcome(), null, checked.detail());
    }

    /** Lists the drafts of a user under the shared side of the maintenance lock; see {@link StoreWriter#drafts}. */
    StoreResult<List<Draft>> drafts(String pseudonym) {
        return clone.guard().shared(() -> parts.drafts().list(pseudonym));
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
        Objects.requireNonNull(author, "author");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(expectedBlobIds, "expectedBlobIds");
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(receipt, "receipt");
        var checked = IdentityTrailers.read(attestation, requiredTrailers);
        if (!checked.isOk()) {
            return SaveResult.NotSaved.of(checked);
        }
        SaveResult result = parts.saves().save(author, Objects.requireNonNull(checked.value()), key, expectedBlobIds,
                message, step, receipt);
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
        Objects.requireNonNull(author, "author");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(receipt, "receipt");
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

    /** Expires the drafts; see {@link StoreWriter#expireDrafts}. */
    StoreResult<List<String>> expireDrafts(Instant now) {
        return parts.expiry().expire(now);
    }
}
