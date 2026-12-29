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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.core.GitIdentity;
import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RepositoryReader;
import org.eclipse.jgit.lib.ObjectId;
import org.jspecify.annotations.Nullable;

/**
 * The writes of one {@link StoreWriter} that name an author: a draft, a save and a finalize (GDR-STORE-19). It checks
 * the arguments, resolves the author of the call through the active {@link PersonDirectory}, the pseudonym of the
 * caller with the caller's address, and hands the call to the {@link CloneWrites} of the opened clone. The directory is
 * asked on every call and nothing is cached; a non-success of the directory is the result of the call, passed on, with
 * nothing read, written or pushed. The class holds no state of its own beyond the two collaborators, so the one place
 * that resolves an author is not the public facade, which only delegates. It is a part of the {@link StoreClone}
 * ({@link StoreClone#authored()}), built by {@link CloneOpening} with the other parts.
 */
final class AuthoredWrites {

    /** The name of the caller argument in the null check of every operation that takes one. */
    private static final String CALLER = "caller";

    private static final String MESSAGE = "message";

    /** The name of the attestation argument in the null check of every operation that takes one. */
    private static final String ATTESTATION = "attestation";

    /** The name of the receipt argument in the null check of the save and the finalize. */
    private static final String RECEIPT = "receipt";

    private final CloneWrites writes;

    private final PersonDirectory persons;

    private AuthoredWrites(CloneWrites writes, PersonDirectory persons) {
        this.writes = writes;
        this.persons = persons;
    }

    /**
     * Builds the author-resolving writes over the writes of an opened clone.
     *
     * @param writes  the writes of the opened clone
     * @param persons the active person directory, which resolves every author
     * @return the writes
     * @throws NullPointerException if an argument is {@code null}
     */
    static AuthoredWrites over(CloneWrites writes, PersonDirectory persons) {
        return new AuthoredWrites(Objects.requireNonNull(writes, "writes"), Objects.requireNonNull(persons, "persons"));
    }

    /**
     * Resolves the pseudonym of a caller through the active {@link PersonDirectory}; see
     * {@link StoreWriter#pseudonym(Caller)}.
     *
     * @param caller the caller
     * @return {@link StoreOutcome#OK} with the pseudonym, or the non-success of the directory
     * @throws NullPointerException if {@code caller} is {@code null}; an exception of the directory propagates
     *                              unchanged
     */
    StoreResult<String> pseudonym(Caller caller) {
        Objects.requireNonNull(caller, CALLER);
        StoreResult<String> resolved = persons.pseudonym(caller.authority(), caller.subject());
        if (!resolved.isOk()) {
            return resolved;
        }
        String pseudonym = Objects.requireNonNull(resolved.value(), "pseudonym");
        String expected = caller.expectedPseudonym();
        if (expected != null && !expected.equals(pseudonym)) {
            return StoreResult.passOn(GitResult.of(GitOutcome.CONFLICT, Caller.IDENTITY_CHANGED));
        }
        return StoreResult.ok(pseudonym);
    }

    /**
     * Resolves the author of a write: the pseudonym of the caller through the active directory, with the caller's
     * address.
     *
     * @param caller the caller
     * @return {@link StoreOutcome#OK} with the author, or the non-success of {@link #pseudonym(Caller)}
     */
    private StoreResult<Author> author(Caller caller) {
        StoreResult<String> resolved = pseudonym(caller);
        if (!resolved.isOk()) {
            return new StoreResult<>(resolved.outcome(), null, resolved.detail());
        }
        return StoreResult.ok(new Author(Objects.requireNonNull(resolved.value()), caller.email()));
    }

    /**
     * Writes a draft; see {@link Binaries#draft(Caller, DocumentKey, List, Map, String)}.
     *
     * @param caller   the caller
     * @param key      the document or entry
     * @param edits    the edits
     * @param binaries the upload per path
     * @param message  the commit message
     * @return the result of the draft, or the non-success of the directory
     * @throws NullPointerException if an argument is {@code null}; an exception of the directory propagates unchanged
     */
    StoreResult<String> draft(Caller caller, DocumentKey key, List<GitTreeEdit> edits, Map<String, BinaryRef> binaries,
            String message) {
        return draft(caller, key, edits, binaries, Map.of(), message, false);
    }

    /**
     * Writes a draft onto the files the caller read; see
     * {@link Binaries#draft(Caller, DocumentKey, List, Map, Map, String)}.
     *
     * @param caller          the caller
     * @param key             the document or entry
     * @param edits           the edits
     * @param binaries        the upload per path
     * @param expectedBlobIds the full blob id the caller read per path, the zero id for a path read as absent
     * @param message         the commit message
     * @return the result of the draft, the non-success of the directory, or {@link StoreOutcome#MALFORMED} for an
     *         expected blob id that is no full object id or an expected path that is no path of a repository
     * @throws NullPointerException if an argument, a path or an expected blob id is {@code null}; an exception of the
     *                              directory propagates unchanged
     */
    StoreResult<String> draft(Caller caller, DocumentKey key, List<GitTreeEdit> edits, Map<String, BinaryRef> binaries,
            Map<String, String> expectedBlobIds, String message) {
        Map<String, ObjectId> expected = new HashMap<>();
        for (Map.Entry<String, String> expectation : Map.copyOf(
                Objects.requireNonNull(expectedBlobIds, "expectedBlobIds")).entrySet()) {
            if (!RepositoryReader.isRepositoryPath(expectation.getKey())) {
                return StoreResult.of(StoreOutcome.MALFORMED, Binaries.INVALID_EXPECTED_PATH);
            }
            if (!GitIdentity.isFullCommitId(expectation.getValue())) {
                return StoreResult.of(StoreOutcome.MALFORMED, ExplicitSave.INVALID_EXPECTED_BLOB_ID);
            }
            expected.put(expectation.getKey(), ObjectId.fromString(expectation.getValue()));
        }
        return draft(caller, key, edits, binaries, expected, message, false);
    }

    /**
     * Writes a draft only where the caller holds none; see
     * {@link Binaries#newDraft(Caller, DocumentKey, List, Map, String)}.
     *
     * @param caller   the caller
     * @param key      the document or entry
     * @param edits    the edits
     * @param binaries the upload per path
     * @param message  the commit message
     * @return the result of the draft, or the non-success of the directory
     * @throws NullPointerException if an argument is {@code null}; an exception of the directory propagates unchanged
     */
    StoreResult<String> newDraft(Caller caller, DocumentKey key, List<GitTreeEdit> edits,
            Map<String, BinaryRef> binaries, String message) {
        return draft(caller, key, edits, binaries, Map.of(), message, true);
    }

    /**
     * Discards the caller's draft of a document or entry; see {@link StoreWriter#discardDraft}.
     *
     * @param caller the caller
     * @param key    the document or entry
     * @return the result of the discard, or the non-success of the directory
     * @throws NullPointerException if an argument is {@code null}; an exception of the directory propagates unchanged
     */
    StoreResult<Void> discardDraft(Caller caller, DocumentKey key) {
        Objects.requireNonNull(caller, CALLER);
        Objects.requireNonNull(key, "key");
        StoreResult<Author> author = author(caller);
        if (!author.isOk()) {
            return new StoreResult<>(author.outcome(), null, author.detail());
        }
        return writes.discard(Objects.requireNonNull(author.value()), key);
    }

    /**
     * Checks an attestation as a save checks it; see {@link StoreWriter#checkAttestation}.
     *
     * @param attestation what the application attests about the caller
     * @return the result of the check
     */
    StoreResult<Void> checkAttestation(Attestation attestation) {
        return writes.checkAttestation(Objects.requireNonNull(attestation, ATTESTATION));
    }

    /**
     * Writes the draft commit that takes back changes of a draft; see {@link StoreWriter#restoreDraft}.
     *
     * @param caller   the caller
     * @param key      the document or entry
     * @param edits    the edits that take the changes back
     * @param staged   the full id of the draft commit whose changes are taken back
     * @param expected the full id of the draft commit the caller read
     * @param message  the commit message
     * @return the result of the write, or the non-success of the directory
     * @throws NullPointerException     if an argument is {@code null}; an exception of the directory propagates
     *                                  unchanged
     * @throws IllegalArgumentException if a commit id is no full object id
     */
    StoreResult<String> restoreDraft(Caller caller, DocumentKey key, List<GitTreeEdit> edits, String staged,
            String expected, String message) {
        var restored = DraftReferences.Restored.of(staged, expected);
        Objects.requireNonNull(caller, CALLER);
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(edits, "edits");
        Objects.requireNonNull(message, MESSAGE);
        StoreResult<Author> author = author(caller);
        if (!author.isOk()) {
            return new StoreResult<>(author.outcome(), null, author.detail());
        }
        return writes.restore(Objects.requireNonNull(author.value()), key, edits, restored, message);
    }

    private StoreResult<String> draft(Caller caller, DocumentKey key, List<GitTreeEdit> edits,
            Map<String, BinaryRef> binaries, Map<String, ObjectId> expected, String message, boolean onlyNew) {
        Objects.requireNonNull(caller, CALLER);
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(edits, "edits");
        Objects.requireNonNull(binaries, "binaries");
        Objects.requireNonNull(message, MESSAGE);
        StoreResult<Author> author = author(caller);
        if (!author.isOk()) {
            return new StoreResult<>(author.outcome(), null, author.detail());
        }
        Author resolved = Objects.requireNonNull(author.value());
        return writes.draft(resolved, key, new CloneWrites.DraftContent(edits, binaries, expected), message, onlyNew);
    }

    /**
     * Saves after the arguments were checked and the author was resolved through the directory; a non-success of the
     * directory is the save's {@link SaveResult.NotSaved}, nothing read or written.
     *
     * @param caller          the caller
     * @param attestation     what the application attests about the caller
     * @param key             the document or entry
     * @param expectedBlobIds the blob ids the caller loaded per path
     * @param message         the commit message
     * @param step            the per-attempt step, or {@code null} for none
     * @param receipt         the receipt of the call, filled by the save before its events are emitted
     * @return the result of the save
     * @throws NullPointerException if an argument other than {@code step} is {@code null}; an exception of the
     *                              directory propagates unchanged
     */
    SaveResult save(Caller caller, Attestation attestation, DocumentKey key, Map<String, String> expectedBlobIds,
            String message, @Nullable SaveStep step, SaveReceipt receipt) {
        Objects.requireNonNull(caller, CALLER);
        Objects.requireNonNull(attestation, ATTESTATION);
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(expectedBlobIds, "expectedBlobIds");
        Objects.requireNonNull(message, MESSAGE);
        Objects.requireNonNull(receipt, RECEIPT);
        StoreResult<Author> author = author(caller);
        if (!author.isOk()) {
            return SaveResult.NotSaved.of(author);
        }
        return writes.save(Objects.requireNonNull(author.value()), attestation, key, expectedBlobIds, message, step,
                receipt);
    }

    /**
     * Saves from the step alone after the arguments were checked and the author was resolved through the directory;
     * a non-success of the directory is the save's {@link SaveResult.NotSaved}, nothing read or written.
     *
     * @param caller      the caller
     * @param attestation what the application attests about the caller
     * @param key         the document or entry
     * @param message     the commit message
     * @param step        the per-attempt step
     * @param receipt     the receipt of the call, filled by the save before its events are emitted
     * @return the result of the save
     * @throws NullPointerException if an argument is {@code null}; an exception of the directory propagates unchanged
     */
    SaveResult saveFromStep(Caller caller, Attestation attestation, DocumentKey key, String message, SaveStep step,
            SaveReceipt receipt) {
        Objects.requireNonNull(caller, CALLER);
        Objects.requireNonNull(attestation, ATTESTATION);
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(message, MESSAGE);
        Objects.requireNonNull(step, "step");
        Objects.requireNonNull(receipt, RECEIPT);
        StoreResult<Author> author = author(caller);
        if (!author.isOk()) {
            return SaveResult.NotSaved.of(author);
        }
        return writes.saveFromStep(Objects.requireNonNull(author.value()), attestation, key, message, step, receipt);
    }

    /**
     * Finalizes after the arguments were checked and the author was resolved through the directory; a non-success of
     * the directory is the finalize's result, nothing fetched, written or pushed.
     *
     * @param caller           the caller
     * @param attestation      what the application attests about the caller
     * @param key              the document or numbered entry
     * @param expectedCommitId the commit to finalize, or {@code null} for the tip of the branch
     * @param receipt          the receipt of the call, filled by the finalize before its events are emitted
     * @return the result of the finalize
     * @throws NullPointerException if an argument other than {@code expectedCommitId} is {@code null}; an exception of
     *                              the directory propagates unchanged
     */
    StoreResult<Version> finalizeVersion(Caller caller, Attestation attestation, DocumentKey key,
            @Nullable String expectedCommitId, SaveReceipt receipt) {
        Objects.requireNonNull(caller, CALLER);
        Objects.requireNonNull(attestation, ATTESTATION);
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(receipt, RECEIPT);
        StoreResult<Author> author = author(caller);
        if (!author.isOk()) {
            return new StoreResult<>(author.outcome(), null, author.detail());
        }
        return writes.finalizeVersion(Objects.requireNonNull(author.value()), attestation, key, expectedCommitId,
                receipt);
    }
}
