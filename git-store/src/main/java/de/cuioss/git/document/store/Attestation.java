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

import java.util.List;
import java.util.Objects;

/**
 * What an application attests about the user behind a save or a finalize: an ordered list of {@link Trailer}s that the
 * store writes verbatim, in their order, after the trailer {@code Actor} into the signed save or version commit
 * (GDR-STORE-13).
 * <p>
 * The store never interprets an attestation. It reads {@link #trailers()} exactly once per save or finalize, before
 * anything is read from or written to the clone, and checks the syntax only: every key consists of ASCII letters,
 * digits and {@code -}, the form of a trailer key of {@code git interpret-trailers} (checked against its manual of Git
 * 2.56.1), of at most 64 characters; every value is on one line, without a control character, without U+2028 or
 * U+2029 and without the bidirectional formatting characters U+202A to U+202E, of at most 1024 characters; there are
 * at most 32 trailers; no key occurs twice and none is reserved ({@code Actor}, {@code Identity-Verification} or
 * {@code Source-Commit}, the trailer a version commit names its finalized source commit with), each compared without
 * regard to case, as Git compares trailer keys. A violation ends
 * the save or finalize with {@link StoreOutcome#MALFORMED} before anything is written, with a detail naming the position
 * and the rule, never a key or a value; so does a key that the configuration list {@code commit.required-trailers}
 * names and the attestation lacks.
 * <p>
 * An application may implement this interface with a type of its own, for example to carry typed values that its
 * verifier reads back; the store sees only {@link #trailers()}, which it calls once per save or finalize before
 * anything is read from or written to the clone. An implementation returns its trailers and throws nothing; the store
 * catches nothing around the call, so an exception it throws propagates unchanged to the caller of the save or
 * finalize, with nothing written. An implementation that returns {@code null} ends the call with
 * {@link StoreOutcome#MALFORMED} and the detail {@code attestation: no trailers}.
 * <p>
 * What goes into an attestation is the application's duty: the store writes every value into the history of the
 * repository for good, so an attestation carries no personal data beyond what the application deliberately records
 * (GDR-NFR-3). The store keeps every value out of its result details, exceptions and logs.
 * <p>
 * {@link #verified(Attestation)} marks an attestation as verified; after its trailers the store writes the trailer
 * {@code Identity-Verification: performed}. The factory is public, so the trailer records that the caller of the store
 * states that a verification ran: the store checks no verification and cannot check one. {@code git-forms} marks an
 * attestation only after the verifier of the application confirmed the identity of the user.
 *
 * @since 0.1
 */
public interface Attestation {

    /**
     * Returns the trailers to write, in their order.
     *
     * @return the trailers, possibly empty
     */
    List<Trailer> trailers();

    /**
     * Builds an attestation from trailers, checking their syntax as the store checks it on every save and finalize.
     *
     * @param trailers the trailers, in the order they are written
     * @return {@link StoreOutcome#OK} with an immutable attestation of the trailers; {@link StoreOutcome#MALFORMED}
     *         with a detail naming the position and the rule, for example {@code attestation: trailer 2: key invalid},
     *         never a key or a value
     * @throws NullPointerException if {@code trailers} or one of them is {@code null}
     */
    static StoreResult<Attestation> of(Trailer... trailers) {
        Objects.requireNonNull(trailers, "trailers");
        List<Trailer> copied = List.of(trailers);
        var checked = IdentityTrailers.check(copied);
        if (!checked.isOk()) {
            return StoreResult.of(StoreOutcome.MALFORMED, Objects.requireNonNull(checked.detail()));
        }
        return StoreResult.ok(new IdentityTrailers.Fixed(copied));
    }

    /**
     * Returns the attestation without trailers: the commit carries the trailer {@code Actor} only.
     *
     * @return the empty attestation
     */
    static Attestation empty() {
        return IdentityTrailers.Fixed.EMPTY;
    }

    /**
     * Marks an attestation as verified: the store writes its trailers and after them the trailer
     * {@code Identity-Verification: performed}. The trailer records that the caller of the store states that a
     * verification of the user ran; the store checks no verification. Marking a marked attestation again returns it.
     *
     * @param attestation the attestation
     * @return the marked attestation, whose {@link #trailers()} are those of {@code attestation}
     * @throws NullPointerException if {@code attestation} is {@code null}
     */
    static Attestation verified(Attestation attestation) {
        Objects.requireNonNull(attestation, "attestation");
        return attestation instanceof IdentityTrailers.Verified ? attestation
                : new IdentityTrailers.Verified(attestation);
    }
}
