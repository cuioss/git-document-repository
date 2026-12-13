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


import org.jspecify.annotations.Nullable;

/**
 * The user who calls a write of the store: the authority and the subject the application authenticated, and the
 * address the application supplies.
 * <p>
 * The store never writes the authority or the subject: it asks the active {@link PersonDirectory} for the pseudonym of
 * the pair on every draft, save and finalize (GDR-STORE-19), and names the user in the history by that pseudonym only.
 * {@link #toString()} renders neither the authority, the subject nor the address (GDR-NFR-3).
 * <p>
 * A caller may {@linkplain #expecting(String) expect} a pseudonym: an operation of several writes, a transition of
 * {@code git-forms} for example, resolves the pseudonym once and expects it on every write, so that the directory
 * answering another one between two writes, a binding published meanwhile, ends the write as
 * {@link de.cuioss.git.document.core.GitOutcome#CONFLICT} with the detail {@value #IDENTITY_CHANGED}, nothing written.
 * The expectation is a check against the directory's answer, never a source of the author: the directory still
 * resolves it on every write.
 *
 * @param authority         the authority the subject belongs to
 * @param subject           the subject within that authority
 * @param email             the author address; {@code null} when none is known. It is written only when
 *                          {@code commit.email} is {@code true} (see {@link StoreConfiguration.Commit}, GDR-STORE-8)
 * @param expectedPseudonym the pseudonym the directory must answer for the pair, or {@code null} for no check
 * @since 0.1
 */
public record Caller(String authority, String subject, @Nullable String email, @Nullable String expectedPseudonym) {

    /**
     * The detail of a write refused because the directory answers another pseudonym than the one the caller expects; it
     * names no pseudonym.
     */
    public static final String IDENTITY_CHANGED = "identity: the pseudonym of the caller changed during the operation";

    /**
     * Checks the components.
     *
     * @param authority the authority
     * @param subject   the subject
     * @param email     the address, or {@code null}
     * @param expectedPseudonym the expected pseudonym, or {@code null}
     * @throws NullPointerException     if {@code authority} or {@code subject} is {@code null}
     * @throws IllegalArgumentException if the address is blank or contains {@code <}, {@code >}, a carriage return, a
     *                                  line feed or a NUL character; the message names the component, never its value
     */
    public Caller {
        Objects.requireNonNull(authority, "authority");
        Objects.requireNonNull(subject, "subject");
        CommitIdentities.checkAddress(email);
    }

    /**
     * Creates a caller that expects no pseudonym.
     *
     * @param authority the authority the subject belongs to
     * @param subject   the subject within that authority
     * @param email     the author address, or {@code null}
     * @throws NullPointerException     if {@code authority} or {@code subject} is {@code null}
     * @throws IllegalArgumentException as the canonical constructor
     */
    public Caller(String authority, String subject, @Nullable String email) {
        this(authority, subject, email, null);
    }

    /**
     * Returns this caller expecting a pseudonym on every write, which the directory must answer for the pair; see the
     * class description. The pseudonym is checked, never written in its place.
     *
     * @param pseudonym the pseudonym the directory answered when the operation began
     * @return the caller expecting it
     * @throws NullPointerException if {@code pseudonym} is {@code null}
     */
    public Caller expecting(String pseudonym) {
        return new Caller(authority, subject, email, Objects.requireNonNull(pseudonym, "pseudonym"));
    }

    /**
     * Creates a caller without address.
     *
     * @param authority the authority the subject belongs to
     * @param subject   the subject within that authority
     * @return the caller
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Caller of(String authority, String subject) {
        return new Caller(authority, subject, null);
    }

    /**
     * Renders no component: neither the authority, the subject nor the address (GDR-NFR-3).
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "Caller[]";
    }
}
