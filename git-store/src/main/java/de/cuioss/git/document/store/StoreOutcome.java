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

/**
 * The closed list of outcomes of {@code git-store} (GDR-GEN-3).
 * <p>
 * An operation of {@code git-store}, of a provider of its service interfaces, or of {@code git-timestamp} for its
 * provider reports either one of these constants or a Git outcome it passes on ({@link StoreResult.PassedOn}), always
 * in a {@link StoreResult}; an expected non-success is never signalled by an exception. The list carries no domain
 * term.
 *
 * @since 0.1
 */
public enum StoreOutcome implements StoreResult.Outcome {

    /**
     * Success: the operation completed. A valid anchor proof is a success carrying the time it establishes.
     */
    OK,

    /**
     * Incomplete: raised by a finalize whose version reference is still missing after {@code main} moved, and by a signature
     * verification whose history reaches a shallow boundary.
     */
    INCOMPLETE,

    /**
     * Unavailable: raised when obtaining an anchor proof and the provider cannot be reached, the subject staying
     * pending, by a signing key source that cannot be reached, and by a save whose per-attempt step refused with it
     * ({@code SaveStep.Refusal(UNAVAILABLE)}), nothing being pushed.
     */
    UNAVAILABLE,

    /**
     * Refused: raised when obtaining an anchor proof and the provider refuses it, the subject staying pending, by a
     * signing key source that refuses to sign or to hand out a public key, and by a save whose per-attempt step
     * refused with the default refusal ({@code SaveStep.Refusal()}), nothing being pushed.
     */
    REFUSED,

    /** No proof: raised by anchor verification for a subject that should be anchored and has no proof. */
    NO_PROOF,

    /** Imprint mismatch: raised by anchor verification when the proof is about another object id. */
    IMPRINT_MISMATCH,

    /**
     * Signature invalid: raised by anchor and commit-signature verification when the signature does not verify
     * against the allowed signers, or when the proof cannot be read.
     */
    SIGNATURE_INVALID,

    /**
     * Chain broken: raised by the verification of a chained proof for a gap in the sequence numbers, a wrong
     * predecessor or a decreasing time.
     */
    CHAIN_BROKEN,

    /**
     * Not supported: for a {@code PersonDirectory} provider that cannot evaluate a criterion of the person search, such
     * as unbound entries (GDR-STORE-24, not yet implemented). No operation of {@code git-store} or of its providers
     * raises it today.
     */
    NOT_SUPPORTED,

    /**
     * Managed by source: for a {@code PersonDirectory} provider whose source the operator maintains, when it is asked
     * for a change the operator makes in that source. No operation of {@code git-store} or of its providers raises it
     * today: {@code PersonDirectory} only reads.
     */
    MANAGED_BY_SOURCE,

    /**
     * Malformed: raised at start for a configuration that lacks a required key, holds a malformed value, an invalid or
     * duplicate alias, a remote with user information or an anchor key equal to the commit-signing key, or that names
     * a provider that is missing or not unique; by a {@code Codec} for a content it cannot decode; and by a save whose
     * per-attempt step refused with it ({@code SaveStep.Refusal(MALFORMED)}), nothing being pushed. The detail names
     * the key, alias, path, provider id or, for the step, the target, never the value.
     */
    MALFORMED
}
