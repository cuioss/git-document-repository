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
 * The decision of an {@link IdentityVerifier} about the identity of the user behind a transition (GDR-FORMS-7).
 *
 * @since 0.1
 */
public enum VerificationResult {

    /**
     * The identity is verified: the transition runs, and every save and release commit it writes carries the trailer
     * {@code Identity-Verification: performed} after the attestation.
     */
    VERIFIED,

    /** The identity is not verified: the transition is {@link FormsOutcome#IDENTITY_NOT_VERIFIED}, nothing written. */
    NOT_VERIFIED,

    /**
     * The verifier could not decide, for example because the service it asks is not reachable: the transition ends
     * with the passed-on {@link de.cuioss.git.document.store.StoreOutcome#UNAVAILABLE}, nothing written. It is never
     * read as {@link #NOT_VERIFIED}.
     */
    UNAVAILABLE
}
