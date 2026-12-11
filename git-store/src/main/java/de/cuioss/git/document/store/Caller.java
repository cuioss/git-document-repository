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
 *
 * @param authority the authority the subject belongs to
 * @param subject   the subject within that authority
 * @param email     the author address; {@code null} when none is known. It is written only when {@code commit.email}
 *                  is {@code true} (see {@link StoreConfiguration.Commit}, GDR-STORE-8)
 * @since 0.1
 */
public record Caller(String authority, String subject, @Nullable String email) {

    /**
     * Checks the components.
     *
     * @param authority the authority
     * @param subject   the subject
     * @param email     the address, or {@code null}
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
