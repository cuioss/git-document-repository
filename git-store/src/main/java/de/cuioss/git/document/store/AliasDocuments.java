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

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;


import org.jspecify.annotations.Nullable;

/**
 * The documents of one logical alias across the repositories it names (GDR-STORE-31): the index of every repository of
 * the alias, the one it starts with first and each repository it rolled over to after it.
 * <p>
 * An alias that rolls over writes its new documents to a further repository from a day on
 * ({@link StoreRepository#from()}); its earlier documents stay where they are. A link names the alias and not the
 * repository, so {@link #locate(String, String)} answers which repository holds a document, and {@link #documents()}
 * lists the documents of each repository for its retention. Neither writes or deletes anything: the store deletes no
 * document, and the operator deletes a whole repository after its retention period.
 * <p>
 * The application opens one {@link StoreWriter} and one {@link StoreIndex} per repository of the alias and passes the
 * indexes here. It creates a new document through the writer of {@link #current(Instant)}; a document stays in the
 * repository it was created in, and its transitions run through the writer of that repository. An instance holds no
 * state of its own and may serve every thread. It does not close the indexes.
 *
 * @since 0.1
 */
public final class AliasDocuments {

    /** The detail of an alias the registry does not hold. */
    static final String UNKNOWN_ALIAS = "alias: no entry of the registry";

    /** The detail of indexes that are not exactly those of the repositories of the alias. */
    static final String OTHER_INDEXES = "indexes: not one index for every repository of the alias";

    /** The start of the detail of every refusal that names an index by the position of its entry. */
    private static final String POSITION_PREFIX = "indexes[";

    /** The problem of an index that was opened over the writer of another entry than the one it is given for. */
    static final String OTHER_ENTRY = "an index of another repository than its entry";

    /** The problem of an index that declares a collection at another path than the path of its entry. */
    static final String OTHER_PATH = "a collection that does not lie below the path of its entry";

    /** The problem of an index that declares a collection with another kind than the writer it was opened over. */
    static final String OTHER_KIND = "a collection of another kind than the writer of its entry declares";

    /** The detail of a listing while an index is stale. */
    static final String STALE = "documents: an index of the alias is stale";

    /** The detail of a listing while a branch of a clone of the alias is behind its fetched tip. */
    static final String HELD = "documents: a branch of the alias is behind its fetched tip";

    private static final Comparator<DocumentKey> KEY_ORDER = Comparator
            .comparing((DocumentKey key) -> key.collection().name()).thenComparing(DocumentKey::id);

    private final String alias;
    private final RepositoryRegistry registry;
    private final List<Indexed> indexed;

    private AliasDocuments(String alias, RepositoryRegistry registry, List<Indexed> indexed) {
        this.alias = alias;
        this.registry = registry;
        this.indexed = indexed;
    }

    /**
     * Brings the indexes of the repositories of an alias together.
     *
     * @param registry the repository registry
     * @param alias    the logical alias
     * @param indexes  the index of every repository of the alias, by its entry of the registry
     * @return {@link StoreOutcome#OK} with the documents of the alias; or {@link StoreOutcome#MALFORMED} with the
     *         detail {@code alias: no entry of the registry} for an alias the registry does not hold,
     *         {@code indexes: not one index for every repository of the alias} when an entry of the alias has no
     *         index or an index is given for another entry,
     *         {@code indexes[<n>]: an index of another repository than its entry} for an index that was not opened
     *         over a writer of its entry ({@link StoreWriter#entry()}), as two indexes given for each other's entry
     *         are: the listing would name the documents of one repository under the retention of another,
     *         {@code indexes[<n>]: a collection of another kind than the writer of its entry declares} for an index
     *         that was opened for a collection its writer declares with another kind: such an index reads other
     *         branches than the writer writes, or
     *         {@code indexes[<n>]: a collection that does not lie below the path of its entry} for an index that was
     *         opened for a collection of another path than {@link StoreRepository#path()} of its entry: such an
     *         index reads the files of another directory than the one the writer of the entry writes, so it would
     *         show none of its documents. {@code <n>} is the zero-based position of the entry among the
     *         repositories of the alias ({@link RepositoryRegistry#repositories(String)}); no detail names the
     *         alias, a remote, a path or a collection
     * @throws NullPointerException if an argument, an entry or an index is {@code null}
     */
    // the wildcard is needed: StoreIndex is final but generic, so a Map<StoreRepository, StoreIndex<Risk>> is no
    // Map<StoreRepository, StoreIndex<?>>; java:S4968 does not see that the type argument differs
    @SuppressWarnings("java:S4968")
    public static StoreResult<AliasDocuments> of(RepositoryRegistry registry, String alias,
            Map<StoreRepository, ? extends StoreIndex<?>> indexes) {
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(alias, "alias");
        Map<StoreRepository, StoreIndex<?>> given = Map.copyOf(Objects.requireNonNull(indexes, "indexes"));
        List<StoreRepository> repositories = registry.repositories(alias);
        if (repositories.isEmpty()) {
            return StoreResult.of(StoreOutcome.MALFORMED, UNKNOWN_ALIAS);
        }
        if (given.size() != repositories.size() || !given.keySet().containsAll(repositories)) {
            return StoreResult.of(StoreOutcome.MALFORMED, OTHER_INDEXES);
        }
        List<Indexed> indexed = new ArrayList<>();
        for (int position = 0; position < repositories.size(); position++) {
            StoreRepository repository = repositories.get(position);
            StoreIndex<?> index = Objects.requireNonNull(given.get(repository), "index");
            if (!index.isOf(repository)) {
                return StoreResult.of(StoreOutcome.MALFORMED, POSITION_PREFIX + position + "]: " + OTHER_ENTRY);
            }
            if (index.collections().stream().anyMatch(declared -> !declared.path().equals(repository.path()))) {
                return StoreResult.of(StoreOutcome.MALFORMED, POSITION_PREFIX + position + "]: " + OTHER_PATH);
            }
            if (index.readsAnotherKind()) {
                return StoreResult.of(StoreOutcome.MALFORMED, POSITION_PREFIX + position + "]: " + OTHER_KIND);
            }
            indexed.add(new Indexed(repository, index));
        }
        return StoreResult.ok(new AliasDocuments(alias, registry, List.copyOf(indexed)));
    }

    /**
     * Returns the logical alias.
     *
     * @return the alias
     */
    public String alias() {
        return alias;
    }

    /**
     * Returns the repositories of the alias.
     *
     * @return the entries of the registry, the one the alias starts with first and each further one by its day
     */
    public List<StoreRepository> repositories() {
        return indexed.stream().map(Indexed::repository).toList();
    }

    /**
     * Returns the repository the alias writes its new documents to at an instant
     * ({@link RepositoryRegistry#current(String, Instant)}).
     *
     * @param now the instant
     * @return the repository
     * @throws NullPointerException if {@code now} is {@code null}
     */
    public StoreRepository current(Instant now) {
        return registry.current(alias, now).orElseThrow();
    }

    /**
     * Finds the repository that holds a document or entry of the alias: the first repository, from the one the alias
     * starts with on, whose index holds the id in the collection on its working branch or on {@code main}.
     * <p>
     * The answer is read from the published values of the indexes only, without a lock, so it may be asked inside the
     * per-attempt step of a save. An index reflects the branches of its clone at its last refresh and holds a document
     * only when a contributor is registered for its collection and returns a value for it (GDR-STORE-9).
     *
     * @param collection the name of the collection
     * @param id         the id of the document or entry within the collection
     * @return the repository, or empty when no index of the alias holds such a document, also for a name that is no
     *         collection of an index and an id that does not fit its kind
     * @throws NullPointerException if an argument is {@code null}
     */
    public Optional<StoreRepository> locate(String collection, String id) {
        Objects.requireNonNull(collection, "collection");
        Objects.requireNonNull(id, "id");
        for (Indexed one : indexed) {
            if (one.holds(collection, id)) {
                return Optional.of(one.repository());
            }
        }
        return Optional.empty();
    }

    /**
     * Lists the documents of every repository of the alias, for the retention of each repository.
     *
     * @return {@link StoreOutcome#OK} with one element per repository, the one the alias starts with first: the entry
     *         of the registry, with its retention period and the day it was written from, the day the next repository
     *         took over, the keys of the documents and entries its index holds on {@code main} or on a working
     *         branch, by collection and id, and the names of the collections below the path of the entry whose
     *         content the keys do not show in full ({@link RepositoryDocuments#unread()}). Those are read from every
     *         branch of the clone and not asked of a contributor, at a cost that grows with the documents times the
     *         branches, so a document its contributor leaves out
     *         ({@link IndexContributor#contribute}) and one the kind of an indexed collection does not reach name
     *         their collection, and a repository that holds a document on a branch of its clone is never listed
     *         with empty keys and an empty {@code unread}. A document only a tag still holds, on no branch, is in
     *         neither; {@link StoreOutcome#UNAVAILABLE} while an index
     *         of the alias is stale ({@link StoreIndex#isStale()}), is refreshed while the listing reads it, or the
     *         references of its clone or the commit of a branch cannot be read; or {@link StoreOutcome#REFUSED} while
     *         a branch of the clone of a repository of the alias is behind its fetched tip, as a branch any writer of
     *         the clone holds back is ({@link StoreWriter#heldBranches()}, GDR-STORE-26): the index then does not
     *         show its newest commits. The branches are compared with the very index the keys are read from. A
     *         listing that leaves a document out would shorten a retention. The listing is as current as the last
     *         fetch of each clone, and two entries of one alias in one repository
     *         ({@link StoreRepository#physical()}) are listed apart although the repository is deleted as a whole
     */
    public StoreResult<List<RepositoryDocuments>> documents() {
        List<RepositoryDocuments> listed = new ArrayList<>();
        for (int position = 0; position < indexed.size(); position++) {
            Indexed one = indexed.get(position);
            StoreResult<Listed> read = one.listed();
            @Nullable Listed found = read.value();
            if (!read.isOk() || found == null) {
                return new StoreResult<>(read.outcome(), null, read.detail());
            }
            @Nullable LocalDate until = position + 1 < indexed.size() ? indexed.get(position + 1).repository().from()
                    : null;
            listed.add(new RepositoryDocuments(one.repository(), until, found.keys(), found.unread()));
        }
        return StoreResult.ok(List.copyOf(listed));
    }

    /**
     * Renders the alias and the number of its repositories, never a remote or a document.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "AliasDocuments[alias=" + alias + ", repositories=" + indexed.size() + "]";
    }

    /**
     * The documents one repository of an alias holds.
     *
     * @param repository the entry of the registry, with its retention period and the day it is written from
     * @param until      the day the next repository of the alias took over; {@code null} for the last repository
     * @param documents  the keys of the documents and entries the repository holds, by collection and id
     * @param unread     the names of the collections of the repository whose content {@code documents} does not show
     *                   in full, sorted: a collection the index was opened for no contributor of, whose directory
     *                   {@code <path>/<name>} below the path of the entry a branch holds; and a collection of the
     *                   index of which a branch holds a file that belongs to none of {@code documents}, as a
     *                   document its contributor leaves out. In a collection of the index, a file whose name starts
     *                   with a dot directly below the collection, such as the counter file, names nothing. What is
     *                   named is not always a document: a directory of that name form that is no collection and a
     *                   file of no document are named as well. The retention of the repository is not decided by
     *                   {@code documents} alone
     * @since 0.1
     */
    public record RepositoryDocuments(StoreRepository repository, @Nullable LocalDate until,
    List<DocumentKey> documents, List<String> unread) {

        /**
         * Checks the components and copies the keys and the names.
         *
         * @param repository the entry of the registry
         * @param until      the day the next repository took over, or {@code null}
         * @param documents  the keys
         * @param unread     the names of the collections whose content the keys do not show in full
         * @throws NullPointerException if {@code repository}, {@code documents}, a key, {@code unread} or a name is
         *                              {@code null}
         */
        public RepositoryDocuments {
            Objects.requireNonNull(repository, "repository");
            documents = List.copyOf(documents);
            unread = List.copyOf(unread);
        }
    }

    /** What the listing reads of one repository: the keys of its index and the collections they do not show in full. */
    private record Listed(List<DocumentKey> keys, List<String> unread) {
    }

    /** One repository of the alias with its index. */
    private record Indexed(StoreRepository repository, StoreIndex<?> index) {

        boolean holds(String collection, String id) {
            for (DocumentCollection declared : index.collections()) {
                if (declared.name().equals(collection)) {
                    @Nullable DocumentKey key = DocumentKey.of(declared, id).value();
                    return key != null && (index.entries(StoreReferences.target(key), declared).containsKey(key)
                            || index.entries(StoreReferences.MAIN, declared).containsKey(key));
                }
            }
            return false;
        }

        /**
         * The keys of one published index and the collections below the path of the entry they do not show in full;
         * UNAVAILABLE for an index that is stale or was refreshed meanwhile, REFUSED for one that shows less than its
         * clone has fetched.
         */
        StoreResult<Listed> listed() {
            return listed(index, repository.path());
        }

        private static <E> StoreResult<Listed> listed(StoreIndex<E> index, String path) {
            StoreIndex.View<E> view = index.view();
            if (index.isStale()) {
                return StoreResult.of(StoreOutcome.UNAVAILABLE, STALE);
            }
            TreeSet<DocumentKey> keys = new TreeSet<>(KEY_ORDER);
            for (String source : view.sources()) {
                for (DocumentCollection declared : index.collections()) {
                    view.sourceEntries(source, declared).ifPresent(entries -> keys.addAll(entries.entries().keySet()));
                }
            }
            boolean behind;
            List<String> unread;
            try {
                // asked of the captured view, so a hold a later refresh publishes cannot pass as complete
                behind = index.behindFetched(view);
                unread = index.unreadCollections(view, path, keys);
            } catch (IOException _) {
                return StoreResult.of(StoreOutcome.UNAVAILABLE, STALE);
            }
            // a refresh marks the index stale before it publishes, so an unchanged view between two answers of
            // "not stale" is one a complete refresh published
            if (!holdSame(view, index.view(), index.collections()) || index.isStale()) {
                return StoreResult.of(StoreOutcome.UNAVAILABLE, STALE);
            }
            if (behind) {
                return StoreResult.of(StoreOutcome.REFUSED, HELD);
            }
            return StoreResult.ok(new Listed(List.copyOf(keys), unread));
        }
    }

    /**
     * Whether two views hold the same sources at the same commits with the same entries. The commits are compared
     * apart from the entries: an index opened for no contributor holds none, and the listing reads its sources all
     * the same.
     */
    static <E> boolean holdSame(StoreIndex.View<E> one, StoreIndex.View<E> other,
            Collection<DocumentCollection> collections) {
        return one.commits().equals(other.commits()) && one.sources().stream().allMatch(source -> collections.stream()
                .allMatch(collection -> one.sourceEntries(source, collection)
                        .equals(other.sourceEntries(source, collection))));
    }
}
