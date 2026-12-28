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
import java.util.Set;


import org.eclipse.jgit.lib.ObjectId;

/**
 * The service interface of an anchor provider (GDR-STORE-15): it obtains a proof that an object existed at a time, and
 * verifies a stored proof.
 * <p>
 * At most one provider is active, named by {@code anchor.provider}; without one the store anchors nothing. A provider
 * only obtains and verifies proofs: which subjects are anchored is decided by the store (GDR-STORE-16). A proof is
 * bytes the store does not interpret; the store keeps it as a note under {@code refs/notes/anchors/<id>}
 * (GDR-STORE-17). A refusing, unreachable or throwing provider never blocks or fails a save, a finalize or a fetch: the
 * due checks those operations hand on run on the caller's executor ({@link StoreSchedules#anchorPeriodically}).
 * <p>
 * Every provider uses the outcomes of {@link StoreOutcome} identically, always in a {@link StoreResult}, never as an
 * exception: a refusal is {@link StoreOutcome#REFUSED} and an authority that cannot be reached
 * {@link StoreOutcome#UNAVAILABLE}. The store catches nothing around a call of the provider. An exception of
 * {@link #obtain} ends the due check with its subject pending and propagates unchanged to the caller of
 * {@link StoreWriter#anchor()}, or to the caller's executor. There, in the periodic due check, it ends the periodic
 * anchoring: the store logs that end once ({@code GIT_STORE-116}) and {@link AnchorSchedule#failure()} returns the
 * exception; in a due check handed over after a save, a finalize or a fetch, it ends only that due check, ends no
 * schedule and logs no end. An exception of
 * {@link #id()} or {@link #verify} ends the verification of {@link AnchorVerification} and propagates unchanged to its
 * caller.
 * <p>
 * The detail of a non-success of {@link #obtain} is not trusted with a secret: the store passes it on, to the caller
 * of {@link StoreWriter#anchor()} in {@link StoreWriter.Anchoring#reason()} and to the log record
 * {@code GIT_STORE-111}, only when it equals one of the texts the provider declares in {@link #refusalDetails()}.
 * Every other detail is dropped: the caller and the log learn the outcome, followed by
 * {@code anchor: the provider declares no such detail}. The detail of {@link #verify} is
 * never passed on.
 *
 * @since 0.1
 */
public interface AnchorProvider {

    /**
     * Returns the id of the provider, the value {@code anchor.provider} names it by; it also names the notes reference
     * {@code refs/notes/anchors/<id>} of its proofs.
     * <p>
     * The id must match {@code [a-z0-9-]+}, the alphabet of a repository alias, to be selectable: a configured
     * {@code anchor.provider} outside that alphabet is refused at start as {@link StoreOutcome#MALFORMED}, so no
     * configured id can match a provider whose id lies outside it, and the start stops with the refusal that no
     * provider has the id of {@code anchor.provider}.
     *
     * @return the id, never blank; of the form {@code [a-z0-9-]+} to be selectable
     */
    String id();

    /**
     * Obtains a proof that the subject exists now.
     * <p>
     * The store reads the commit time of the subject, the committer time of the anchored commit, from the commit and
     * passes it along: the provider {@code signed} refuses when its clock is more than
     * {@code anchor.signed.max-clock-skew} behind it (GDR-STORE-18). A provider whose authority keeps its own time, such
     * as {@code rfc3161}, may ignore it.
     *
     * @param repository the alias of the repository of the subject
     * @param subject    the object id of the subject
     * @param commitTime the commit time of the subject
     * @param previous   the previous proof of this provider in the repository; empty for the first
     * @return {@link StoreOutcome#OK} with the proof, {@link StoreOutcome#UNAVAILABLE} when the provider cannot be
     * reached, or {@link StoreOutcome#REFUSED} when it refuses or answers with an error; the subject stays pending
     * on a non-success
     */
    StoreResult<byte[]> obtain(String repository, ObjectId subject, Instant commitTime, byte[] previous);

    /**
     * Returns the details of a non-success of {@link #obtain} the store may pass on to the caller of
     * {@link StoreWriter#anchor()} and to its log.
     * <p>
     * Each is a fixed text that names a rule, such as a clock behind the previous proof, and never a value: no key, no
     * path, no address, no part of a proof and nothing an authority answered
     * (GDR-NFR-3). The store compares the detail of a refusal with these texts and passes on only
     * one it finds among them, so a provider that declares none, the default, has its outcome passed on and no
     * detail. The store reads the set after a non-success of {@link #obtain}, catching nothing around the call.
     *
     * @return the details that may be passed on, never {@code null}; empty by default
     */
    default Set<String> refusalDetails() {
        return Set.of();
    }

    /**
     * Verifies a stored proof of the subject.
     *
     * @param subject  the object id of the subject
     * @param proof    the stored proof
     * @param previous the proof preceding it in the chain of this provider; empty for the first
     * @return {@link StoreOutcome#OK} with the time the proof establishes, {@link StoreOutcome#IMPRINT_MISMATCH} for a
     * proof about another object id, {@link StoreOutcome#SIGNATURE_INVALID} also for a proof that cannot be read,
     * or {@link StoreOutcome#CHAIN_BROKEN}
     */
    StoreResult<Instant> verify(ObjectId subject, byte[] proof, byte[] previous);
}
