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
package de.cuioss.git.document.core;

import java.util.List;
import java.util.Objects;


import org.eclipse.jgit.lib.Ref;

/**
 * The answer of {@link RepositoryReader#listing(org.eclipse.jgit.lib.Repository, String)}: the references below a
 * prefix and, beside them, the loose reference files below it that are no reference (GDR-CORE-23). A caller that
 * decides for each name by itself, as a hold of branches does, takes a damaged name for a fault of that name and goes
 * on with the others; a caller that decides from the whole list uses
 * {@link RepositoryReader#references(org.eclipse.jgit.lib.Repository, String)}, which ends at the first damaged file.
 * <p>
 * A damaged name holds the name of a reference, which may hold a pseudonym: a detail or a log line that carries it
 * follows the rule of its module (GDR-NFR-3).
 *
 * @param references the references JGit answers, in its order; a damaged file above an entry of {@code packed-refs}
 *                   is among them with the older value of that entry
 * @param damaged    the full names of the loose reference files that are no reference: empty, cut off, without an
 *                   object id or not readable; sorted
 * @since 0.1
 */
public record ReferenceListing(List<Ref> references, List<String> damaged) {

    /**
     * Copies the components.
     *
     * @param references the references
     * @param damaged    the damaged names
     * @throws NullPointerException if a component or an element is {@code null}
     */
    public ReferenceListing {
        references = List.copyOf(Objects.requireNonNull(references, "references"));
        damaged = List.copyOf(Objects.requireNonNull(damaged, "damaged"));
    }
}
