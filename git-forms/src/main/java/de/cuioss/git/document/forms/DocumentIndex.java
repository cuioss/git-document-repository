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
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.stream.Collectors;


import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.Finder;
import de.cuioss.git.document.store.IndexContributor;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TagCatalog;
import de.cuioss.git.document.store.TagCriteria;
import de.cuioss.git.document.store.TypedLink;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The document search of one repository (GDR-FORMS-11): the {@link Finder} of the documents and entries of its kinds
 * over the query record {@link DocumentQuery}, built on the in-memory index of {@code git-store} and the one library
 * index entry per document, {@link DocumentEntry}.
 * <p>
 * The application opens one {@link StoreIndex} of the repository with {@link #contributors(Collection)} for the kinds
 * it keeps there, and creates the search over that index. A search reads, per document, the current entry: the one of
 * the indexed target branch of its key, else the one of {@code main}, as {@link DocumentTransitions} reads the state.
 * It answers for that one repository; an application with several merges the lists.
 * <p>
 * {@link #find(DocumentQuery)} returns every match as a {@link Hit}, the key with its entry, so that no lookup per
 * key follows. Without the criterion {@code dueAtOrBefore} the matches are in key order: by the name of the
 * collection, then by the id. With it each match names its due deadlines with their due instants, earliest first, and
 * the matches are ordered by their earliest due instant, then by key.
 * <p>
 * What the search answers instead of a list:
 * <ul>
 * <li>{@link StoreOutcome#UNAVAILABLE} when the index is stale ({@link StoreIndex#isStale()}) or a refresh changed it while the
 * search asked, both with the detail {@value #STALE}, when a tag criterion names a tag of a catalog the {@link CatalogResolver} cannot read, and, for a
 * search with {@code dueAtOrBefore}, when the state history of a document cannot be read from the clone. A Git outcome
 * is never passed on.</li>
 * <li>{@link StoreOutcome#MALFORMED} for a criterion that is malformed or unknown, the detail naming its position and
 * the rule: a {@code kind} the search was not built for, a {@code state} no searched kind has, a stage of
 * {@code openStages} no searched kind declares, {@code personalData} when no searched kind marks a field with
 * {@value FormSchema#PERSONAL}, and a tag criterion that is no reference {@code catalogs/<catalog>/<id>}, names
 * no tag catalog applying to documents or names no entry of its catalog. Such a criterion is never answered with an
 * empty list.</li>
 * <li>{@link StoreOutcome#MALFORMED} as well for a document of a searched kind that cannot be decoded, whether or not
 * it would match: the search fails as a whole and returns no partial list. The detail names the key of the document
 * and the problem. A document whose stored data do not match the schema is searched like every other: its tag fields and
 * its fields marked as personal data are found from the structure of the schema.</li>
 * </ul>
 * No detail names a value of a criterion, a tag, a name or a field value (GDR-NFR-3). The search only reads: the
 * published values of the index, the catalog resolver and, for a due search, the history of the clone. It holds no
 * state beyond its arguments and may serve every thread, as far as its resolver does.
 *
 * @since 0.1
 */
public final class DocumentIndex implements Finder<DocumentIndex.Hit, DocumentQuery> {

    /** The detail of a search over a stale index. */
    public static final String STALE = "documents: the index is stale";

    /** The detail of a search that names a kind the search was not built for. */
    static final String UNKNOWN_KIND = "kind: no kind of the search";

    /** The detail of a search that names a state no searched kind has. */
    static final String UNKNOWN_STATE = "state: no state of a searched kind";

    /** The detail of a search that names a stage no searched kind declares. */
    static final String UNKNOWN_STAGE = "openStages: no stage of a searched kind";

    /**
     * The detail of a search for personal data over kinds that mark none. An empty list would read as a statement that
     * no document holds any, which a schema without a mark does not make.
     */
    static final String NOTHING_MARKED = "personalData: no searched kind marks personal data";

    /** The rule of a tag criterion outside the form of a reference. */
    static final String NOT_A_REFERENCE = "not of the form catalogs/<catalog>/<id>";

    /** The rule of a tag criterion whose catalog is no tag catalog applying to documents. */
    static final String NOT_FOR_DOCUMENTS = "no tag catalog that applies to documents";

    /** The rule of a tag criterion that names no entry of its catalog. */
    static final String UNKNOWN_TAG = "no entry of its tag catalog";

    /** The rule of a tag criterion whose catalog cannot be read. */
    static final String CATALOG_UNREADABLE = "catalog: unreadable";

    /** The problem of a document whose file or part cannot be decoded. */
    static final String UNDECODABLE = "the file cannot be read";

    /** The problem of a document whose state history cannot be read. */
    static final String HISTORY_UNREADABLE = "the state history cannot be read";

    private static final String DETAIL_PREFIX = "documents: ";

    private static final Comparator<DocumentKey> KEY_ORDER = Comparator
            .comparing((DocumentKey key) -> key.collection().name()).thenComparing(DocumentKey::id);

    private final Map<String, Searched> kinds;
    private final StoreIndex<DocumentEntry> index;
    private final Repository clone;
    private final CatalogResolver catalogs;

    /**
     * Creates the document search of a repository.
     *
     * @param definitions the kinds the search covers, each with its schema and workflow: kinds of one repository
     * @param index       the index of that repository, opened with {@link #contributors(Collection)} of the same
     *                    kinds
     * @param clone       the bare clone of the writer the index reads, only read, for the history of a document file
     * @param catalogs    the resolver that declares the tag catalogs and resolves the tags of a query
     * @throws NullPointerException     if an argument or a definition is {@code null}
     * @throws IllegalArgumentException if no definition is given, two definitions share the id of their kind or their
     *                                  collection, the kinds name more than one repository, the index was opened
     *                                  without the collection of a kind, or the collection or the layout of a kind
     *                                  cannot be created; the message names the rule only
     */
    public DocumentIndex(Collection<DocumentDefinition> definitions, StoreIndex<DocumentEntry> index, Repository clone,
            CatalogResolver catalogs) {
        this.kinds = searched(definitions);
        this.index = Objects.requireNonNull(index, "index");
        this.clone = Objects.requireNonNull(clone, "clone");
        this.catalogs = Objects.requireNonNull(catalogs, "catalogs");
        requireIndexed(index, kinds.values().stream().map(Searched::collection).toList());
    }

    /**
     * Refuses an index that was opened without one of the collections. It holds none of the documents there, so an
     * answer from it would say that there is none.
     *
     * @param index       the index
     * @param collections the collections an answer covers
     * @throws IllegalArgumentException if the index lacks one of them; the message names the rule only
     */
    static void requireIndexed(StoreIndex<?> index, List<DocumentCollection> collections) {
        if (!Set.copyOf(index.collections()).containsAll(collections)) {
            throw new IllegalArgumentException("index: opened without a collection of the kinds");
        }
    }

    /**
     * The contributor to register for the collection of a kind when the application opens its {@link StoreIndex}: it
     * builds the {@link DocumentEntry} of every document or entry of that collection from the kind's schema and
     * workflow, keeping its state, its name (GDR-FORMS-14), the status per stage, what the deadlines of the workflow
     * need, its tags and the JSON Pointers of the fields marked as personal data that hold a value (GDR-FORMS-21), never
     * other data. A document without its file is left out; one that cannot be read is kept
     * as {@link DocumentEntry#unreadable()}, so that a search and {@link Deadlines#statuses} report it. So is one whose
     * file, status or part is no regular file, such as a symbolic link, or is larger than 16 MiB; any other such file
     * beside them changes nothing. The contributor reads no attached file.
     *
     * @param definition the kind, its schema and its workflow
     * @return the contributor
     * @throws NullPointerException     if {@code definition} is {@code null}
     * @throws IllegalArgumentException if the collection or the layout of the kind cannot be created
     */
    public static IndexContributor<DocumentEntry> contributor(DocumentDefinition definition) {
        return Told.of(Objects.requireNonNull(definition, "definition"));
    }

    /**
     * The contributor of a kind that also answers for the paths the index tells without their content
     * ({@link IndexContributor.Document#withheld()}): a document whose entry is built from one of them is there and
     * cannot be read, never one without that file, which for its status would be the initial state.
     *
     * @param entries the contributor of the documents whose every file is handed over
     * @param layout  the layout of the kind
     * @param parts   the properties a document keeps in a file of their own
     */
    private record Told(DocumentEntries entries, DocumentLayout layout, List<String> parts)
            implements IndexContributor<DocumentEntry> {

        static Told of(DocumentDefinition definition) {
            return new Told(new DocumentEntries(definition),
                    new DocumentLayout(definition.kind(), definition.schema()), definition.schema().splitProperties());
        }

        @Override
        public @Nullable DocumentEntry contribute(Document document) {
            if (document.withheld().isEmpty() || !document.key().collection().equals(entries.collection())) {
                return entries.contribute(document);
            }
            @Nullable String file = layout.document(document.key().id()).value();
            if (file != null && document.withheld().contains(file)) {
                return DocumentEntry.unreadable();
            }
            @Nullable DocumentEntry entry = entries.contribute(document);
            // without its file it is no document, whatever lies beside
            return entry == null || file == null || !lacksAFile(document, file) ? entry : DocumentEntry.unreadable();
        }

        /** Whether the status or a part of a document is one of the paths told without their content. */
        private boolean lacksAFile(Document document, String file) {
            return document.withheld().contains(DocumentStatus.path(file)) || parts.stream()
                    .map(property -> layout.part(document.key().id(), property).value())
                    .anyMatch(path -> path != null && document.withheld().contains(path));
        }

        @Override
        public boolean reads(String path) {
            return entries.reads(path);
        }
    }

    /**
     * The contributors of several kinds by their collection, as {@link StoreIndex#open} takes them.
     *
     * @param definitions the kinds, each with its schema and workflow
     * @return the contributor of every kind, by the collection of the kind, in the order given
     * @throws NullPointerException     if {@code definitions} or a definition is {@code null}
     * @throws IllegalArgumentException if two kinds share a collection, or the collection or the layout of a kind
     *                                  cannot be created
     */
    public static Map<DocumentCollection, IndexContributor<DocumentEntry>> contributors(
            Collection<DocumentDefinition> definitions) {
        Objects.requireNonNull(definitions, "definitions");
        Map<DocumentCollection, IndexContributor<DocumentEntry>> contributors = new LinkedHashMap<>();
        for (DocumentDefinition definition : definitions) {
            Told told = Told.of(Objects.requireNonNull(definition, "definition"));
            if (contributors.put(told.entries().collection(), told) != null) {
                throw new IllegalArgumentException("definitions: two kinds of one collection");
            }
        }
        return contributors;
    }

    private static Map<String, Searched> searched(Collection<DocumentDefinition> definitions) {
        Objects.requireNonNull(definitions, "definitions");
        Map<String, Searched> kinds = new LinkedHashMap<>();
        Set<DocumentCollection> collections = contributors(definitions).keySet();
        for (DocumentDefinition definition : definitions) {
            Kind kind = definition.kind();
            if (kinds.put(kind.id(), new Searched(definition, DocumentEntries.collection(kind),
                    new Deadlines(definition))) != null) {
                throw new IllegalArgumentException("definitions: two kinds of one id");
            }
        }
        if (collections.isEmpty()) {
            throw new IllegalArgumentException("definitions: no kind");
        }
        if (definitions.stream().map(definition -> definition.kind().repository()).distinct().count() > 1) {
            throw new IllegalArgumentException("definitions: kinds of more than one repository");
        }
        return kinds;
    }

    /**
     * Returns the documents and entries that satisfy every criterion of the query.
     *
     * @param query the query record; its values are never logged or named in a detail
     * @return {@link StoreOutcome#OK} with the matches, possibly none, in key order, or for a query with
     *         {@code dueAtOrBefore} by earliest due instant and then key; {@link StoreOutcome#UNAVAILABLE} for a stale
     *         index, one a refresh changed while the search asked, a tag catalog that cannot be read or a state history that cannot be read;
     *         {@link StoreOutcome#MALFORMED} for a malformed or unknown criterion, naming its position, and for a
     *         document of a searched kind that cannot be decoded, naming its key and the problem
     * @throws NullPointerException if {@code query} is {@code null}
     */
    @Override
    public StoreResult<List<Hit>> find(DocumentQuery query) {
        Objects.requireNonNull(query, "query");
        // one refusal order: an unavailable index, then a malformed query, then the documents
        Optional<StoreIndex.View<DocumentEntry>> published = current(index::view, index::isStale, collections());
        if (published.isEmpty()) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, STALE);
        }
        @Nullable String kind = query.kind();
        @Nullable Searched named = kind == null ? null : kinds.get(kind);
        if (kind != null && named == null) {
            return StoreResult.of(StoreOutcome.MALFORMED, UNKNOWN_KIND);
        }
        List<Searched> searched = named == null ? List.copyOf(kinds.values()) : List.of(named);
        Optional<StoreResult<List<Hit>>> refused = refusedCriterion(query, searched);
        if (refused.isPresent()) {
            return refused.get();
        }
        List<Hit> hits = new ArrayList<>();
        // one index for every kind, the one found current above: a refresh meanwhile changes nothing of this search
        Reading reading = new Reading(published.get(), new CloneReader(clone));
        for (Searched one : searched) {
            Optional<StoreResult<List<Hit>>> failed = matches(one, query, reading, hits);
            if (failed.isPresent()) {
                return failed.get();
            }
        }
        Comparator<Hit> byKey = Comparator.comparing(Hit::key, KEY_ORDER);
        hits.sort(query.dueAtOrBefore() == null ? byKey
                : Comparator.comparing((Hit hit) -> hit.due().getFirst().due()).thenComparing(byKey));
        return StoreResult.ok(List.copyOf(hits));
    }

    /**
     * The published index, when it is known to be current: the index is not stale while it is published. An index is
     * stale from the report of a move until a refresh has published every source, so a view read before and after
     * {@link StoreIndex#isStale()} answers {@code false} was the current one in between. One that a refresh replaced
     * meanwhile by another content may have been published stale and is not answered from, nor is one that is stale once
     * the second view is read. Two views are compared by what they hold, since a view names no refresh.
     *
     * @param view        reads the published index
     * @param stale       tells whether the index is stale
     * @param collections the collections that are read from the view
     * @return the view, or empty for an index that is stale or was refreshed meanwhile
     */
    static Optional<StoreIndex.View<DocumentEntry>> current(Supplier<StoreIndex.View<DocumentEntry>> view,
            BooleanSupplier stale, Collection<DocumentCollection> collections) {
        StoreIndex.View<DocumentEntry> published = view.get();
        return !stale.getAsBoolean() && holdSame(published, view.get(), collections) && !stale.getAsBoolean()
                ? Optional.of(published) : Optional.empty();
    }

    /** Whether two views hold the same sources at the same commits with the same entries. */
    private static boolean holdSame(StoreIndex.View<DocumentEntry> one, StoreIndex.View<DocumentEntry> other,
            Collection<DocumentCollection> collections) {
        Set<String> sources = one.sources();
        return sources.equals(other.sources()) && sources.stream().allMatch(source -> collections.stream()
                .allMatch(collection -> one.sourceEntries(source, collection)
                        .equals(other.sourceEntries(source, collection))));
    }

    private Set<DocumentCollection> collections() {
        return kinds.values().stream().map(Searched::collection).collect(Collectors.toUnmodifiableSet());
    }

    /** The refusal of a state, a stage, a mark or a tag criterion the searched kinds do not know, or empty. */
    private Optional<StoreResult<List<Hit>>> refusedCriterion(DocumentQuery query, List<Searched> searched) {
        @Nullable String state = query.state();
        if (state != null
                && searched.stream().noneMatch(one -> one.definition().units().states().contains(state))) {
            return Optional.of(StoreResult.of(StoreOutcome.MALFORMED, UNKNOWN_STATE));
        }
        for (String stage : query.openStages()) {
            if (searched.stream().flatMap(one -> one.definition().stages().stages().stream())
                    .noneMatch(declared -> declared.name().equals(stage))) {
                return Optional.of(StoreResult.of(StoreOutcome.MALFORMED, UNKNOWN_STAGE));
            }
        }
        if (query.personalData()
                && searched.stream().allMatch(one -> one.definition().schema().personalLocations().isEmpty())) {
            return Optional.of(StoreResult.of(StoreOutcome.MALFORMED, NOTHING_MARKED));
        }
        return refusedTag(query.tags());
    }

    /**
     * The refusal of the tag criteria, rule by rule as the other finders refuse them: a reference of another form,
     * then one of no tag catalog applying to documents, then one whose catalog cannot be read, then one that names no
     * entry. Each names the position of the first such reference in the order {@code allOf}, {@code anyOf},
     * {@code noneOf}, never the reference.
     */
    private Optional<StoreResult<List<Hit>>> refusedTag(TagCriteria criteria) {
        Optional<String> malformed = criteria.firstPosition(tag -> !TagCriteria.isReference(tag));
        if (malformed.isPresent()) {
            return Optional.of(refused(StoreOutcome.MALFORMED, malformed.get(), NOT_A_REFERENCE));
        }
        Optional<String> foreign = criteria.firstPosition(tag -> catalogs.tagCatalog(catalog(tag))
                .filter(declared -> declared.appliesTo(TagCatalog.Carrier.DOCUMENTS)).isEmpty());
        if (foreign.isPresent()) {
            return Optional.of(refused(StoreOutcome.MALFORMED, foreign.get(), NOT_FOR_DOCUMENTS));
        }
        // each tag is resolved once: both rules below read the same answer, also when the catalog changes meanwhile
        Map<String, StoreResult<Boolean>> resolved = new HashMap<>();
        for (List<String> tags : List.of(criteria.allOf(), criteria.anyOf(), criteria.noneOf())) {
            tags.forEach(tag -> resolved.computeIfAbsent(tag, this::resolve));
        }
        Optional<String> unreadable = criteria.firstPosition(tag -> !resolved.get(tag).isOk());
        if (unreadable.isPresent()) {
            return Optional.of(refused(StoreOutcome.UNAVAILABLE, unreadable.get(), CATALOG_UNREADABLE));
        }
        return criteria.firstPosition(tag -> !Boolean.TRUE.equals(resolved.get(tag).value()))
                .map(position -> refused(StoreOutcome.MALFORMED, position, UNKNOWN_TAG));
    }

    private StoreResult<Boolean> resolve(String tag) {
        return TagCriteria.reference(tag).map(link -> catalogs.resolve(link.catalog(), link.id()))
                .orElseGet(() -> StoreResult.ok(false));
    }

    private static String catalog(String tag) {
        return TagCriteria.reference(tag).map(TypedLink.CatalogLink::catalog).orElse("");
    }

    private static StoreResult<List<Hit>> refused(StoreOutcome outcome, String position, String rule) {
        return StoreResult.of(outcome, "tags." + position + ": " + rule);
    }

    /**
     * Adds the matches of one kind to {@code hits}.
     *
     * @return the failure that ends the whole search, or empty
     */
    private Optional<StoreResult<List<Hit>>> matches(Searched searched, DocumentQuery query, Reading reading,
            List<Hit> hits) {
        CloneReader files = reading.files();
        for (Map.Entry<DocumentKey, Indexed> current : current(reading.view(), searched.collection()).entrySet()) {
            DocumentKey key = current.getKey();
            DocumentEntry entry = current.getValue().entry();
            if (!entry.isReadable()) {
                return Optional.of(malformed(key, UNDECODABLE));
            }
            if (matchesEntry(query, entry)) {
                Optional<StoreResult<List<Hit>>> failed = addHit(searched, query, files, current, hits);
                if (failed.isPresent()) {
                    return failed;
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Adds a document that satisfies the criteria on its entry: as it is for a search without {@code dueAtOrBefore},
     * else only when a deadline of its current state is due at or before that instant and not met, with those
     * deadlines.
     *
     * @return the failure of the read of its state history, which ends the whole search, or empty
     */
    private Optional<StoreResult<List<Hit>>> addHit(Searched searched, DocumentQuery query, CloneReader files,
            Map.Entry<DocumentKey, Indexed> current, List<Hit> hits) {
        DocumentKey key = current.getKey();
        DocumentEntry entry = current.getValue().entry();
        @Nullable Instant at = query.dueAtOrBefore();
        if (at == null) {
            hits.add(new Hit(key, entry, List.of()));
            return Optional.empty();
        }
        FormsResult<List<Deadlines.Tracked>> tracked = searched.deadlines().tracked(clone, files, key,
                current.getValue(), at);
        if (!tracked.isOk()) {
            // the entry is readable here, so a failure is a read of the clone: the source cannot be read
            return Optional.of(StoreResult.of(StoreOutcome.UNAVAILABLE, detail(key, HISTORY_UNREADABLE)));
        }
        List<Due> due = Objects.requireNonNull(tracked.value()).stream()
                .filter(found -> found.status() == Deadlines.Status.MISSED)
                .map(found -> new Due(found.deadline(), found.due()))
                .sorted(Comparator.comparing(Due::due)).toList();
        if (!due.isEmpty()) {
            hits.add(new Hit(key, entry, due));
        }
        return Optional.empty();
    }

    /** Whether an entry satisfies the criteria on its own fields: state, open stages, personal data and tags. */
    private static boolean matchesEntry(DocumentQuery query, DocumentEntry entry) {
        @Nullable String state = query.state();
        if (state != null && !state.equals(entry.state())) {
            return false;
        }
        for (String stage : query.openStages()) {
            if (entry.stages().get(stage) != StageStatus.OPEN) {
                return false;
            }
        }
        if (query.personalData() && entry.personalFields().isEmpty()) {
            return false;
        }
        @Nullable List<String> tags = entry.tags();
        return query.tags().matches(tags == null ? List.of() : tags);
    }

    private static StoreResult<List<Hit>> malformed(DocumentKey key, String problem) {
        return StoreResult.of(StoreOutcome.MALFORMED, detail(key, problem));
    }

    private static String detail(DocumentKey key, String problem) {
        return DETAIL_PREFIX + key.collection().name() + "/" + key.id() + ": " + problem;
    }

    /**
     * The current entry of every document of a collection, in key order: the one of the indexed target branch of its
     * key, else the one of {@code main}, with the commit of the source it was read from. All are read from one
     * published index, so a refresh in between cannot pair them wrongly.
     */
    static Map<DocumentKey, Indexed> current(StoreIndex.View<DocumentEntry> index, DocumentCollection collection) {
        Map<DocumentKey, Indexed> current = new TreeMap<>(KEY_ORDER);
        for (String source : index.sources()) {
            boolean main = StoreReferences.MAIN.equals(source);
            Optional<StoreIndex.SourceEntries<DocumentEntry>> read = index.sourceEntries(source, collection);
            if (read.isEmpty()) {
                continue;
            }
            String commit = read.get().commitId();
            read.get().entries().forEach((key, entry) -> {
                if (main ? !current.containsKey(key) : source.equals(StoreReferences.target(key))) {
                    current.put(key, new Indexed(commit, entry));
                }
            });
        }
        return current;
    }

    /** What one search reads: one published index and the clone. */
    private record Reading(StoreIndex.View<DocumentEntry> view, CloneReader files) {
    }

    /** A kind of the search with its collection and its deadlines. */
    private record Searched(DocumentDefinition definition, DocumentCollection collection, Deadlines deadlines) {
    }

    /** The entry of a document and the indexed commit of the source it was read from. */
    record Indexed(String commitId, DocumentEntry entry) {
    }

    /**
     * A match of the document search: the key of a document or entry with its library index entry, so that the caller
     * shows or opens it without a lookup per key.
     *
     * @param key   the document or entry
     * @param entry its library index entry, as the index holds it
     * @param due   for a search with {@code dueAtOrBefore}, the deadlines of the current state that are due at or
     *              before the instant and not met, each with its due instant, earliest first and at least one; empty
     *              for every other search
     * @since 0.1
     */
    public record Hit(DocumentKey key, DocumentEntry entry, List<Due> due) {

        /**
         * Checks the components and copies the due deadlines.
         *
         * @param key   the key
         * @param entry the entry
         * @param due   the due deadlines
         * @throws NullPointerException if a component or a due deadline is {@code null}
         */
        public Hit {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(entry, "entry");
            due = List.copyOf(Objects.requireNonNull(due, "due"));
        }
    }

    /**
     * A deadline that is due.
     *
     * @param deadline the deadline of the current state of the document
     * @param due      the instant the deadline is due at, at or before the instant asked about; for a
     *                 {@code review-interval} its latest occurrence at or before that instant
     * @since 0.1
     */
    public record Due(Deadline deadline, Instant due) {

        /**
         * Checks the components.
         *
         * @param deadline the deadline
         * @param due      the due instant
         * @throws NullPointerException if a component is {@code null}
         */
        public Due {
            Objects.requireNonNull(deadline, "deadline");
            Objects.requireNonNull(due, "due");
        }

        /**
         * Returns a text form without the due instant, which for a deadline of a field is a value of the document.
         *
         * @return the record name with the rule of the deadline
         */
        @Override
        public String toString() {
            return "Due[rule=" + deadline.rule().getClass().getSimpleName() + "]";
        }
    }
}
