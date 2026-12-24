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

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import de.cuioss.git.document.forms.DocumentTransitions.Definition;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.eclipse.jgit.lib.Repository;

/**
 * The due search of the deadline tests (GDR-FORMS-11): the document search of one kind with the criterion
 * {@code dueAtOrBefore}, its matches flattened to one {@link Due} per due deadline, sorted by due instant and then by
 * the id of the key, so that a deadline test names the deadlines it expects one by one. The order of the matches
 * themselves is the subject of {@code DocumentSearchTest}.
 */
final class DueSearch {

    /** A resolver for a search without tag criteria: it resolves nothing and declares no tag catalog. */
    static final CatalogResolver NO_CATALOGS = (catalog, id) -> StoreResult.of(StoreOutcome.UNAVAILABLE, "unused");

    private DueSearch() {
    }

    /**
     * Searches the documents of one kind with a deadline due at or before an instant.
     *
     * @param definition the kind
     * @param index      the index of its repository
     * @param clone      the clone the index reads
     * @param at         the instant
     * @return the result of the search, a success flattened to its due deadlines
     */
    static StoreResult<List<Due>> due(Definition definition, StoreIndex<DocumentEntry> index, Repository clone,
            Instant at) {
        var found = new DocumentIndex(List.of(definition), index, clone, NO_CATALOGS)
                .find(DocumentQuery.all().withDueAtOrBefore(at));
        if (!found.isOk()) {
            return new StoreResult<>(found.outcome(), null, found.detail());
        }
        List<Due> due = new ArrayList<>();
        for (DocumentIndex.Hit hit : Objects.requireNonNull(found.value())) {
            hit.due().forEach(one -> due.add(new Due(hit.key(), Objects.requireNonNull(hit.entry().state()),
                    one.deadline(), one.due())));
        }
        due.sort(Comparator.comparing(Due::due).thenComparing(one -> one.key().id()));
        return StoreResult.ok(List.copyOf(due));
    }

    /**
     * The library entry of a document of a kind without stages, name field and tag field.
     *
     * @param state      the state
     * @param fields     the deadline fields
     * @param notHolding the positions of the deadlines whose condition does not hold
     * @return the entry
     */
    static DocumentEntry entry(String state, Map<String, String> fields, Set<Integer> notHolding) {
        return new DocumentEntry(state, null, Map.of(), fields, notHolding, Set.of(), List.of(), List.of());
    }

    /**
     * A deadline of a document that is due.
     *
     * @param key      the document
     * @param state    its current state
     * @param deadline the deadline
     * @param due      its due instant
     */
    record Due(DocumentKey key, String state, Deadline deadline, Instant due) {
    }
}
