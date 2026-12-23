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

/**
 * The query record of the draft search (GDR-STORE-25), the {@link Finder} {@link StoreWriter#draftFinder()} returns:
 * the drafts of one user, named by the pseudonym the drafts are kept under
 * ({@code refs/drafts/<pseudonym>/<collection>/<id>}, GDR-STORE-2).
 * <p>
 * The record holds the pseudonym as given and checks only that it is not {@code null}: the finder refuses a pseudonym
 * outside {@code [A-Za-z0-9-]+} as {@link StoreOutcome#MALFORMED} with the detail {@code pseudonym: invalid}, which
 * names the criterion and never its value.
 *
 * @param pseudonym the pseudonym of the user whose drafts are searched
 * @since 0.1
 */
public record DraftQuery(String pseudonym) {

    /**
     * Checks the pseudonym.
     *
     * @param pseudonym the pseudonym
     * @throws NullPointerException if {@code pseudonym} is {@code null}
     */
    public DraftQuery {
        Objects.requireNonNull(pseudonym, "pseudonym");
    }

    /**
     * Returns the query of the drafts of one user.
     *
     * @param pseudonym the pseudonym of the user
     * @return the query
     * @throws NullPointerException if {@code pseudonym} is {@code null}
     */
    public static DraftQuery of(String pseudonym) {
        return new DraftQuery(pseudonym);
    }

    /**
     * Renders the type only, never the pseudonym (GDR-NFR-3).
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "DraftQuery";
    }
}
