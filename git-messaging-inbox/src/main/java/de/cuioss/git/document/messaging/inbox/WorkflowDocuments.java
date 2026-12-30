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
package de.cuioss.git.document.messaging.inbox;

import java.util.Collection;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.forms.CatalogResolver;
import de.cuioss.git.document.forms.DocumentEntry;
import de.cuioss.git.document.forms.DocumentIndex;
import de.cuioss.git.document.forms.DocumentQuery;
import de.cuioss.git.document.forms.DocumentDefinition;
import de.cuioss.git.document.forms.Kind;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.IndexContributor;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TypedLink.DocumentLink;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The documents of one repository with their kinds, over which the tasks (GDR-INBOX-6) and the due notifications
 * (GDR-INBOX-7) are computed: the document search of {@code git-forms} and what it does not answer, the definition and
 * the typed link of a match.
 */
final class WorkflowDocuments {

    /** The detail of a query that names a kind the search was not built for. */
    static final String UNKNOWN_KIND = "kind: no kind of the search";

    /** The order of documents: by collection, then by id. */
    static final Comparator<DocumentKey> KEY_ORDER = Comparator
            .comparing((DocumentKey key) -> key.collection().name()).thenComparing(DocumentKey::id);

    /** The searches name no tag, so the resolver of the tags is never asked. */
    private static final CatalogResolver NO_TAGS = (_, _) -> StoreResult.of(StoreOutcome.UNAVAILABLE,
            "tags: not searched");

    private final Map<DocumentCollection, Entries> kinds = new LinkedHashMap<>();
    private final DocumentIndex documents;

    /**
     * A kind with the contributor that builds the index entry of its documents.
     *
     * @param definition  the kind
     * @param contributor its contributor
     */
    record Entries(DocumentDefinition definition, IndexContributor<DocumentEntry> contributor) {
    }

    /**
     * Creates the documents of a repository.
     *
     * @param definitions the kinds
     * @param index       the index of the repository, opened with the contributors of the same kinds
     * @param clone       the bare clone the index reads
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException as {@link DocumentIndex} throws it
     */
    WorkflowDocuments(Collection<DocumentDefinition> definitions, StoreIndex<DocumentEntry> index, Repository clone) {
        this.documents = new DocumentIndex(definitions, index, clone, NO_TAGS);
        // the contributors come in the order of the definitions
        Iterator<DocumentDefinition> ordered = definitions.iterator();
        DocumentIndex.contributors(definitions).forEach((collection, contributor) -> kinds.put(collection,
                new Entries(ordered.next(), contributor)));
    }

    /**
     * The kinds a query covers.
     *
     * @param kind the id of a kind, or {@code null} for all
     * @return the kinds, or {@link StoreOutcome#MALFORMED} for an id that is no kind of the search
     */
    StoreResult<List<DocumentDefinition>> searched(@Nullable String kind) {
        List<DocumentDefinition> searched = kinds.values().stream().map(Entries::definition)
                .filter(definition -> kind == null || definition.kind().id().equals(kind)).toList();
        return searched.isEmpty() ? StoreResult.of(StoreOutcome.MALFORMED, UNKNOWN_KIND) : StoreResult.ok(searched);
    }

    /** The document search. */
    StoreResult<List<DocumentIndex.Hit>> find(DocumentQuery query) {
        return documents.find(query);
    }

    /** The kind of a match of the search. */
    Entries entries(DocumentKey key) {
        return Objects.requireNonNull(kinds.get(key.collection()), "a match is of a kind of the search");
    }

    /** The typed link of a match of the search. */
    DocumentLink link(DocumentKey key) {
        Kind kind = entries(key).definition().kind();
        return new DocumentLink(kind.repository(), kind.id(), key.id());
    }
}
