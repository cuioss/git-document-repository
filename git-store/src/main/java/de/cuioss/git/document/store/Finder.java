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

/**
 * The search contract of every module above {@code git-core} (GDR-STORE-22): a search is one call
 * {@link #find(Object)} with one query record. A read that names its subject by a key is a lookup and no finder: it
 * returns one result.
 * <p>
 * Every implementation keeps this contract:
 * <ul>
 * <li>It only reads.</li>
 * <li>Its criteria are the components of the query record. A match satisfies every criterion the record sets; an
 * option that widens a search, such as retired entries, restricts nothing.</li>
 * <li>It returns the matches in an order it states, the same for the same data, and answers for one repository. The
 * result is not paged.</li>
 * <li>It refuses a malformed or unknown criterion as {@link StoreOutcome#MALFORMED}, with a detail naming the position
 * of the criterion in the query record, such as {@code tags.allOf[1]}, and never its value (GDR-NFR-3). It never
 * answers such a criterion with an empty list.</li>
 * <li>It answers {@link StoreOutcome#UNAVAILABLE} when its source is stale or cannot be read, a failed read of a Git
 * object included.</li>
 * <li>It answers a criterion it cannot evaluate at all as {@link StoreOutcome#NOT_SUPPORTED}.</li>
 * <li>It reports every expected outcome as a result and throws nothing beyond the {@link NullPointerException} of a
 * {@code null} query.</li>
 * </ul>
 *
 * @param <T> the type of a match
 * @param <Q> the query record
 * @since 0.1
 */
@FunctionalInterface
public interface Finder<T, Q> {

    /**
     * Returns the matches of a query.
     *
     * @param query the query record
     * @return {@link StoreOutcome#OK} with the matches in the order the finder states, possibly none;
     *         {@link StoreOutcome#MALFORMED} for a malformed or unknown criterion, the detail naming its position and
     *         never its value; {@link StoreOutcome#UNAVAILABLE} for a source that is stale or cannot be read;
     *         {@link StoreOutcome#NOT_SUPPORTED} for a criterion the finder cannot evaluate
     * @throws NullPointerException if {@code query} is {@code null}
     */
    StoreResult<List<T>> find(Q query);
}
