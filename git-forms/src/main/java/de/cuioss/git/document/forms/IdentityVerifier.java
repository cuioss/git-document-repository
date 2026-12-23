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
package de.cuioss.git.document.forms;

/**
 * The verification of the identity of the user behind a transition, decided by the application (GDR-FORMS-7,
 * ADR-0009).
 * <p>
 * {@code git-forms} never checks an identity itself: for a transition whose {@link Transition#stepUp()} is
 * {@code true}, {@link DocumentTransitions#perform} calls the verifier the application passed to
 * {@link DocumentTransitions}, and only a {@link VerificationResult#VERIFIED} lets the transition run. The verifier is
 * called once per perform of such a transition, a resumed finalize included, after the transition was looked up and
 * the {@link AccessCheck} granted the rights the workflow declares, before anything is written, outside every lock of the store, so it may take the time a renewed authentication of the
 * user takes. It is never called for a transition that does not require verification.
 * <p>
 * The interface names no protocol: how the application establishes the identity, from the attestation it passed, a
 * session or a renewed sign-in, is its own decision. A verifier that cannot decide returns
 * {@link VerificationResult#UNAVAILABLE}, which is never read as not verified; a verifier reports every expected
 * failure, an unreachable identity provider included, that way, never by an exception. {@code git-forms} catches
 * nothing around the call: an exception a verifier throws, of whatever type, propagates unchanged to the caller of
 * {@link DocumentTransitions#perform}, {@link DocumentTransitions#complete} or {@link DocumentTransitions#reopen}, and
 * nothing has been written, the draft, the working or collection branch and {@code main} staying unchanged. A verifier
 * that returns {@code null} against its contract ends the transition with the passed-on
 * {@link de.cuioss.git.document.core.GitOutcome#FAILED}.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface IdentityVerifier {

    /**
     * Verifies the identity of the user behind a transition.
     *
     * @param request the transition to verify: the attestation of the caller, the author's pseudonym, the document or
     *                entry and the transition
     * @return {@link VerificationResult#VERIFIED} to perform the transition, {@link VerificationResult#NOT_VERIFIED}
     *         to refuse it, or {@link VerificationResult#UNAVAILABLE} when the verifier cannot decide; never
     *         {@code null}
     */
    VerificationResult verifyIdentity(VerificationRequest request);
}
