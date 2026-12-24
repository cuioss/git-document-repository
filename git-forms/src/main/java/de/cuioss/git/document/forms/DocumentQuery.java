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
import java.util.List;
import java.util.Objects;
import java.util.Set;


import de.cuioss.git.document.store.TagCriteria;
import org.jspecify.annotations.Nullable;

/**
 * The query record of the document search (GDR-FORMS-11), the {@link de.cuioss.git.document.store.Finder}
 * {@link DocumentIndex} is. A match satisfies every criterion the record sets; {@link #all()} sets none and matches
 * every document of the kinds the finder was built for.
 * <ul>
 * <li>{@code kind}: the document is of the kind with this id; {@code null} searches every kind of the finder.</li>
 * <li>{@code state}: the document is in this state of its workflow; {@code null} restricts nothing.</li>
 * <li>{@code tags}: the tags the document holds in its tag fields satisfy the {@link TagCriteria}.</li>
 * <li>{@code dueAtOrBefore}: a deadline of the current state of the document is due at or before the instant and
 * not met; each match then names its due deadlines. {@code null} restricts nothing.</li>
 * <li>{@code openStages}: every stage named is open for the document: it applies and is not completed. An empty set
 * restricts nothing.</li>
 * <li>{@code personalData}: the document holds a value in a field its schema marks with {@value FormSchema#PERSONAL}
 * (GDR-FORMS-21); the entry of each match names those fields ({@link DocumentEntry#personalFields()}). {@code false}
 * restricts nothing.</li>
 * </ul>
 * The record holds the criteria as given and checks only that {@code tags}, {@code openStages} and its names are not
 * {@code null}. The finder refuses a criterion that is malformed or unknown as
 * {@link de.cuioss.git.document.store.StoreOutcome#MALFORMED}, naming its position ({@code kind}, {@code state},
 * {@code tags.allOf[0]}, {@code openStages}, {@code personalData}) and never its value.
 *
 * @param kind          the id of the kind, or {@code null}
 * @param state         the state, or {@code null}
 * @param tags          the tag criteria
 * @param dueAtOrBefore the instant a deadline of a match is due at or before, or {@code null}
 * @param openStages    the names of the stages that are open for a match, possibly none
 * @param personalData  whether a match holds a value in a field marked as personal data
 * @since 0.1
 */
public record DocumentQuery(@Nullable String kind, @Nullable String state, TagCriteria tags,
@Nullable Instant dueAtOrBefore, Set<String> openStages, boolean personalData) {

    private static final DocumentQuery ALL = new DocumentQuery(null, null, TagCriteria.none(), null, Set.of(),
            false);

    /**
     * Checks the components and copies the stage names immutably.
     *
     * @param kind          the id of the kind, or {@code null}
     * @param state         the state, or {@code null}
     * @param tags          the tag criteria
     * @param dueAtOrBefore the instant, or {@code null}
     * @param openStages    the stage names
     * @param personalData  whether a match holds personal data
     * @throws NullPointerException if {@code tags}, {@code openStages} or a stage name is {@code null}
     */
    public DocumentQuery {
        Objects.requireNonNull(tags, "tags");
        openStages = Set.copyOf(Objects.requireNonNull(openStages, "openStages"));
    }

    /**
     * Returns the query without a criterion: every document of the kinds of the finder matches.
     *
     * @return the query
     */
    public static DocumentQuery all() {
        return ALL;
    }

    /**
     * Returns the query of the documents of one kind.
     *
     * @param id the id of the kind
     * @return the query
     * @throws NullPointerException if {@code id} is {@code null}
     */
    public static DocumentQuery kind(String id) {
        return ALL.withKind(id);
    }

    /**
     * Returns this query restricted to the documents of one kind.
     *
     * @param id the id of the kind
     * @return the query
     * @throws NullPointerException if {@code id} is {@code null}
     */
    public DocumentQuery withKind(String id) {
        return new DocumentQuery(Objects.requireNonNull(id, "kind"), state, tags, dueAtOrBefore, openStages,
                personalData);
    }

    /**
     * Returns this query restricted to the documents in one state.
     *
     * @param current the state
     * @return the query
     * @throws NullPointerException if {@code current} is {@code null}
     */
    public DocumentQuery withState(String current) {
        return new DocumentQuery(kind, Objects.requireNonNull(current, "state"), tags, dueAtOrBefore, openStages,
                personalData);
    }

    /**
     * Returns this query with the tag criteria.
     *
     * @param criteria the tag criteria
     * @return the query
     * @throws NullPointerException if {@code criteria} is {@code null}
     */
    public DocumentQuery withTags(TagCriteria criteria) {
        return new DocumentQuery(kind, state, criteria, dueAtOrBefore, openStages, personalData);
    }

    /**
     * Returns this query restricted to the documents with a deadline due at or before an instant and not met.
     *
     * @param instant the instant
     * @return the query
     * @throws NullPointerException if {@code instant} is {@code null}
     */
    public DocumentQuery withDueAtOrBefore(Instant instant) {
        return new DocumentQuery(kind, state, tags, Objects.requireNonNull(instant, "dueAtOrBefore"), openStages,
                personalData);
    }

    /**
     * Returns this query restricted to the documents for which every given stage is open.
     *
     * @param stages the names of the stages
     * @return the query
     * @throws NullPointerException if a name is {@code null}
     */
    public DocumentQuery withOpenStages(String... stages) {
        return new DocumentQuery(kind, state, tags, dueAtOrBefore, Set.copyOf(List.of(stages)), personalData);
    }

    /**
     * Returns this query restricted to the documents that hold a value in a field marked as personal data
     * (GDR-FORMS-21). A kind whose schema marks no field has no match: it states nothing about personal data.
     *
     * @return the query
     */
    public DocumentQuery withPersonalData() {
        return new DocumentQuery(kind, state, tags, dueAtOrBefore, openStages, true);
    }

    /**
     * Names the record only: the criteria of a query are data of documents and reach no log message or detail
     * (GDR-NFR-3).
     *
     * @return the name of the record
     */
    @Override
    public String toString() {
        return "DocumentQuery";
    }
}
