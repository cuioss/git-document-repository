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
package de.cuioss.git.document.directory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TagCatalog;
import de.cuioss.git.document.store.TagCriteria;
import org.jspecify.annotations.Nullable;

/**
 * The rules of the tags of a person (GDR-DIR-12): which tags a stored entry holds, which a write may set and which a
 * query may name. A tag is a reference {@code <catalog>:<id>} to an entry of a tag catalog (GDR-DIR-11) whose
 * {@code applies-to} names {@code persons}, within the {@code cardinality} of that catalog.
 * <p>
 * Three reads share the rules, each over the declarations of the configuration and the published catalogs:
 * <ul>
 * <li>{@link #effective(List, Catalogs)} leaves out of the stored tags every invalid one, so the entry stays visible
 * and usable and only that tag is neither returned nor matched: a text outside the form, a tag of a catalog that is no
 * tag catalog applying to persons, an id its catalog does not hold, and every tag of a catalog of the cardinality
 * {@code one} the entry stores more than one of. Whether an id exists is known only while the catalogs are current and
 * the tag catalog is readable: otherwise the tag is returned unchecked, since the directory cannot tell it from a
 * valid one and an outage of a catalog must not hide the tags of every person.</li>
 * <li>{@link #check(List, Collection, Catalogs)} refuses a write that sets an invalid tag, a retired one the entry
 * does not already hold included, as {@link StoreOutcome#MALFORMED} naming the position and the rule, and answers
 * {@link StoreOutcome#UNAVAILABLE} when it cannot read the tag catalog.</li>
 * <li>{@link #checkQuery(TagCriteria, Catalogs, StoreResult)} refuses a criterion that names no tag, so a typing error is a result
 * and never an empty list. A retired tag is a tag: a query may name it.</li>
 * </ul>
 * A tag of a person is personal data: no detail carries a tag, only its position and the rule it breaks (GDR-NFR-3).
 */
final class PersonTags {

    /** The field of a person entry that holds the tags, and the prefix of every position. */
    static final String FIELD = "tags";

    /** The rule of a text outside the form of a reference. */
    static final String NOT_A_REFERENCE = "not of the form <catalog>:<id>";

    /** The rule of a tag whose catalog is no tag catalog that applies to persons. */
    static final String NOT_FOR_PERSONS = "no tag catalog that applies to persons";

    /** The rule of a tag whose catalog holds no entry of its id. */
    static final String UNKNOWN = "no entry of its tag catalog";

    /** The rule of a retired tag the entry does not already hold. */
    static final String RETIRED = "a retired tag";

    /** The rule of a second tag of a catalog whose cardinality is {@code one}. */
    static final String SECOND_OF_ONE = "a second tag of a catalog of the cardinality one";

    /** The rule of a tag a list names twice. */
    static final String DUPLICATE = "a duplicate";

    /** The rule of a tag whose catalog cannot be read. */
    static final String CATALOG_UNREADABLE = CatalogSnapshot.UNREADABLE;

    private PersonTags() {
    }

    /**
     * Returns the tags a stored entry holds: the stored ones without every invalid one, in their stored order and
     * each once.
     *
     * @param stored   the tags as the entry stores them
     * @param catalogs the catalogs of the attachment
     * @return the valid tags, and those whose existence cannot be checked for now
     */
    static List<String> effective(List<String> stored, Catalogs catalogs) {
        if (stored.isEmpty()) {
            return stored;
        }
        StoreResult<CatalogSnapshot> current = catalogs.current();
        return effective(stored, catalogs, current.isOk() ? current.value() : null);
    }

    /**
     * Returns the tags a stored entry holds, checked against one snapshot of the catalogs: a caller that answers
     * for several entries passes the same snapshot for each, so a reread of the catalogs between two of them cannot
     * make it judge the same tag differently.
     *
     * @param stored   the tags as the entry stores them
     * @param catalogs the catalogs of the attachment, for the declarations of the tag catalogs
     * @param snapshot the snapshot the tags are checked against, or {@code null} while the catalogs serve none
     * @return the valid tags, and those whose existence cannot be checked in that snapshot
     */
    static List<String> effective(List<String> stored, Catalogs catalogs, @Nullable CatalogSnapshot snapshot) {
        if (stored.isEmpty()) {
            return stored;
        }
        Map<String, Set<String>> perCatalog = new HashMap<>();
        for (String tag : new LinkedHashSet<>(stored)) {
            if (declaration(tag, catalogs).isPresent()) {
                perCatalog.computeIfAbsent(catalog(tag), _ -> new LinkedHashSet<>()).add(tag);
            }
        }
        List<String> effective = new ArrayList<>();
        for (String tag : new LinkedHashSet<>(stored)) {
            Set<String> ofCatalog = perCatalog.get(catalog(tag));
            if (ofCatalog != null && ofCatalog.contains(tag) && withinCardinality(tag, ofCatalog, catalogs)
                    && !knownAbsent(tag, snapshot)) {
                effective.add(tag);
            }
        }
        return List.copyOf(effective);
    }

    /** Tells whether the tags an entry stores of the catalog of a tag are within the catalog's cardinality. */
    private static boolean withinCardinality(String tag, Set<String> ofCatalog, Catalogs catalogs) {
        return ofCatalog.size() <= 1 || catalogs.tagCatalog(catalog(tag))
                .map(declared -> declared.cardinality() == TagCatalog.Cardinality.MANY).orElse(false);
    }

    /** Tells whether a readable tag catalog of a current snapshot holds no entry of a tag. */
    private static boolean knownAbsent(String tag, @Nullable CatalogSnapshot snapshot) {
        if (snapshot == null) {
            return false;
        }
        Map<String, CatalogEntry> entries = snapshot.entries(catalog(tag));
        return entries != null && !entries.containsKey(id(tag));
    }

    /**
     * Checks the tags a write sets.
     *
     * @param tags     the tags to set, in their order
     * @param kept     the tags the entry already holds as stored, which may stay although retired
     * @param catalogs the catalogs of the attachment
     * @return the tags; {@link StoreOutcome#MALFORMED} with {@code tags[<index>]: <rule>} for the first invalid tag;
     *         {@link StoreOutcome#UNAVAILABLE} when the catalogs are detached or stale, or with
     *         {@code tags[<index>]: catalog: unreadable} for a tag whose catalog cannot be read
     */
    static StoreResult<List<String>> check(List<String> tags, Collection<String> kept, Catalogs catalogs) {
        Objects.requireNonNull(tags, FIELD);
        Objects.requireNonNull(kept, "kept");
        if (tags.isEmpty()) {
            return StoreResult.ok(List.of());
        }
        StoreResult<CatalogSnapshot> current = catalogs.current();
        if (!current.isOk()) {
            return new StoreResult<>(current.outcome(), null, current.detail());
        }
        CatalogSnapshot snapshot = Objects.requireNonNull(current.value());
        Set<String> seen = new HashSet<>();
        Set<String> oneOf = new HashSet<>();
        for (int index = 0; index < tags.size(); index++) {
            String tag = Objects.requireNonNull(tags.get(index), FIELD);
            @Nullable String rule = listRule(tag, kept, catalogs, snapshot, seen, oneOf);
            if (rule != null) {
                return StoreResult.of(outcomeOf(rule), FIELD + "[" + index + "]: " + rule);
            }
        }
        return StoreResult.ok(List.copyOf(tags));
    }

    /**
     * Returns the rule a tag of a list breaks, or {@code null}: the rule of the tag itself, then that of a tag the
     * list held before it, which {@code seen} and {@code oneOf} collect.
     */
    private static @Nullable String listRule(String tag, Collection<String> kept, Catalogs catalogs,
            CatalogSnapshot snapshot, Set<String> seen, Set<String> oneOf) {
        Optional<TagCatalog> declared = declaration(tag, catalogs);
        if (declared.isEmpty()) {
            return formRule(tag);
        }
        @Nullable String rule = setRule(tag, declared.get(), kept, snapshot);
        if (rule != null) {
            return rule;
        }
        if (!seen.add(tag)) {
            return DUPLICATE;
        }
        boolean second = declared.get().cardinality() == TagCatalog.Cardinality.ONE && !oneOf.add(catalog(tag));
        return second ? SECOND_OF_ONE : null;
    }

    /** Returns the outcome of a broken rule: unavailable for a catalog that cannot be read, else malformed. */
    private static StoreOutcome outcomeOf(String rule) {
        return CATALOG_UNREADABLE.equals(rule) ? StoreOutcome.UNAVAILABLE : StoreOutcome.MALFORMED;
    }

    /** Returns the rule a text without a declaration breaks: its form, or its catalog. */
    private static String formRule(String tag) {
        return TagCriteria.isReference(tag) ? NOT_FOR_PERSONS : NOT_A_REFERENCE;
    }

    /** Returns the rule a tag of a declared catalog breaks when a write sets it, or {@code null}. */
    private static @Nullable String setRule(String tag, TagCatalog declared, Collection<String> kept,
            CatalogSnapshot snapshot) {
        Map<String, CatalogEntry> entries = snapshot.entries(declared.name());
        if (entries == null) {
            return CATALOG_UNREADABLE;
        }
        CatalogEntry entry = entries.get(id(tag));
        if (entry == null) {
            return UNKNOWN;
        }
        return entry.retired() && !kept.contains(tag) ? RETIRED : null;
    }

    /**
     * Checks the tag criteria of a query.
     *
     * @param criteria the criteria
     * @param catalogs the catalogs of the attachment
     * @return empty for criteria a search evaluates; else {@link StoreOutcome#MALFORMED} with
     *         {@code tags.<list>[<index>]: <rule>} for a criterion that names no tag, or
     *         {@link StoreOutcome#UNAVAILABLE} when the catalogs are detached or stale or the catalog of a criterion
     *         cannot be read
     */
    static <V> Optional<StoreResult<V>> checkQuery(TagCriteria criteria, Catalogs catalogs,
            StoreResult<CatalogSnapshot> current) {
        if (criteria.isEmpty()) {
            return Optional.empty();
        }
        Optional<String> malformed = criteria.firstPosition(tag -> !TagCriteria.isReference(tag));
        if (malformed.isPresent()) {
            return Optional.of(refused(StoreOutcome.MALFORMED, malformed.get(), NOT_A_REFERENCE));
        }
        Optional<String> foreign = criteria.firstPosition(tag -> declaration(tag, catalogs).isEmpty());
        if (foreign.isPresent()) {
            return Optional.of(refused(StoreOutcome.MALFORMED, foreign.get(), NOT_FOR_PERSONS));
        }
        if (!current.isOk()) {
            return Optional.of(new StoreResult<>(current.outcome(), null, current.detail()));
        }
        CatalogSnapshot snapshot = Objects.requireNonNull(current.value());
        Optional<String> unreadable = criteria.firstPosition(tag -> snapshot.entries(catalog(tag)) == null);
        if (unreadable.isPresent()) {
            return Optional.of(refused(StoreOutcome.UNAVAILABLE, unreadable.get(), CATALOG_UNREADABLE));
        }
        return criteria.firstPosition(tag -> knownAbsent(tag, snapshot))
                .map(position -> refused(StoreOutcome.MALFORMED, position, UNKNOWN));
    }

    private static <V> StoreResult<V> refused(StoreOutcome outcome, String position, String rule) {
        return StoreResult.of(outcome, FIELD + "." + position + ": " + rule);
    }

    /** Returns the declaration of the catalog of a tag when it is a tag catalog that applies to persons. */
    private static Optional<TagCatalog> declaration(String tag, Catalogs catalogs) {
        if (!TagCriteria.isReference(tag)) {
            return Optional.empty();
        }
        return catalogs.tagCatalog(catalog(tag)).filter(declared -> declared.appliesTo(TagCatalog.Carrier.PERSONS));
    }

    private static String catalog(String tag) {
        int colon = tag.indexOf(':');
        return colon < 0 ? "" : tag.substring(0, colon);
    }

    private static String id(String tag) {
        return tag.substring(tag.indexOf(':') + 1);
    }
}
