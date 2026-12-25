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

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * The tag criteria of a query record (GDR-STORE-23): three lists of tag references {@code catalogs/<catalog>/<id>}, each a
 * reference to an entry of a tag catalog ({@link TagCatalog}).
 * <ul>
 * <li>{@code allOf} matches a subject that holds every tag listed;</li>
 * <li>{@code anyOf} matches a subject that holds at least one;</li>
 * <li>{@code noneOf} matches a subject that holds none.</li>
 * </ul>
 * A subject must match every list that is not empty; an empty list restricts nothing, so {@link #none()} matches
 * every subject.
 * <p>
 * The record holds the references as given and checks only that none is {@code null}: a finder refuses a reference
 * outside the form, and one that names no tag, as {@link StoreOutcome#MALFORMED} with the position of the reference
 * ({@link #firstPosition(Predicate)}), so a typing error is a result and never an empty list. {@link #isReference(String)}
 * is the form every finder checks.
 *
 * @param allOf  the tags a match holds all of, possibly none
 * @param anyOf  the tags a match holds at least one of, possibly none
 * @param noneOf the tags a match holds none of, possibly none
 * @since 0.1
 */
public record TagCriteria(List<String> allOf, List<String> anyOf, List<String> noneOf) {

    private static final TagCriteria NONE = new TagCriteria(List.of(), List.of(), List.of());

    /**
     * Copies the lists immutably.
     *
     * @param allOf  the tags a match holds all of
     * @param anyOf  the tags a match holds at least one of
     * @param noneOf the tags a match holds none of
     * @throws NullPointerException if a list or a reference is {@code null}
     */
    public TagCriteria {
        allOf = List.copyOf(Objects.requireNonNull(allOf, "allOf"));
        anyOf = List.copyOf(Objects.requireNonNull(anyOf, "anyOf"));
        noneOf = List.copyOf(Objects.requireNonNull(noneOf, "noneOf"));
    }

    /**
     * Returns the criteria that restrict nothing.
     *
     * @return the criteria with three empty lists
     */
    public static TagCriteria none() {
        return NONE;
    }

    /**
     * Returns the criteria of a subject that holds every given tag.
     *
     * @param tags the tag references
     * @return the criteria
     * @throws NullPointerException if a reference is {@code null}
     */
    public static TagCriteria allOf(String... tags) {
        return new TagCriteria(List.of(tags), List.of(), List.of());
    }

    /**
     * Returns the criteria of a subject that holds at least one of the given tags.
     *
     * @param tags the tag references
     * @return the criteria
     * @throws NullPointerException if a reference is {@code null}
     */
    public static TagCriteria anyOf(String... tags) {
        return new TagCriteria(List.of(), List.of(tags), List.of());
    }

    /**
     * Returns the criteria of a subject that holds none of the given tags.
     *
     * @param tags the tag references
     * @return the criteria
     * @throws NullPointerException if a reference is {@code null}
     */
    public static TagCriteria noneOf(String... tags) {
        return new TagCriteria(List.of(), List.of(), List.of(tags));
    }

    /**
     * Returns these criteria with further tags a match holds all of.
     *
     * @param tags the tag references to add
     * @return the criteria
     * @throws NullPointerException if a reference is {@code null}
     */
    public TagCriteria andAllOf(String... tags) {
        return new TagCriteria(joined(allOf, tags), anyOf, noneOf);
    }

    /**
     * Returns these criteria with further tags a match holds at least one of.
     *
     * @param tags the tag references to add
     * @return the criteria
     * @throws NullPointerException if a reference is {@code null}
     */
    public TagCriteria andAnyOf(String... tags) {
        return new TagCriteria(allOf, joined(anyOf, tags), noneOf);
    }

    /**
     * Returns these criteria with further tags a match holds none of.
     *
     * @param tags the tag references to add
     * @return the criteria
     * @throws NullPointerException if a reference is {@code null}
     */
    public TagCriteria andNoneOf(String... tags) {
        return new TagCriteria(allOf, anyOf, joined(noneOf, tags));
    }

    private static List<String> joined(List<String> held, String... added) {
        List<String> joined = new ArrayList<>(held);
        joined.addAll(List.of(added));
        return joined;
    }

    /**
     * Tells whether the criteria restrict nothing.
     *
     * @return whether the three lists are empty
     */
    public boolean isEmpty() {
        return allOf.isEmpty() && anyOf.isEmpty() && noneOf.isEmpty();
    }

    /**
     * Tells whether a subject holding the given tags matches.
     *
     * @param held the tags the subject holds
     * @return whether it holds every tag of {@code allOf}, at least one of a non-empty {@code anyOf} and none of
     *         {@code noneOf}
     * @throws NullPointerException if {@code held} is {@code null}
     */
    public boolean matches(Collection<String> held) {
        Objects.requireNonNull(held, "held");
        return held.containsAll(allOf) && (anyOf.isEmpty() || anyOf.stream().anyMatch(held::contains))
                && noneOf.stream().noneMatch(held::contains);
    }

    /**
     * Returns the position of the first reference a finder refuses, in the order {@code allOf}, {@code anyOf},
     * {@code noneOf}: the name of its list and its index, such as {@code allOf[1]}. A finder names the criterion it
     * refuses by it and never by the reference.
     *
     * @param refused tells whether a reference is refused
     * @return the position, or empty when no reference is refused
     * @throws NullPointerException if {@code refused} is {@code null}
     */
    public Optional<String> firstPosition(Predicate<String> refused) {
        Objects.requireNonNull(refused, "refused");
        return position("allOf", allOf, refused).or(() -> position("anyOf", anyOf, refused))
                .or(() -> position("noneOf", noneOf, refused));
    }

    private static Optional<String> position(String list, List<String> references, Predicate<String> refused) {
        for (int index = 0; index < references.size(); index++) {
            if (refused.test(references.get(index))) {
                return Optional.of(list + "[" + index + "]");
            }
        }
        return Optional.empty();
    }

    /**
     * Tells whether a text has the form of a tag reference, {@code catalogs/<catalog>/<id>}: the text of a
     * {@link TypedLink.CatalogLink}, with the name of a catalog of the form {@code [a-z0-9-]+} and the id of an entry
     * of the form {@code [A-Za-z0-9_-]+}.
     *
     * @param text the text
     * @return whether it is a reference
     * @throws NullPointerException if {@code text} is {@code null}
     */
    public static boolean isReference(String text) {
        return reference(text).isPresent();
    }

    /**
     * Reads a text as a tag reference, {@code catalogs/<catalog>/<id>}.
     *
     * @param text the text
     * @return the catalog and the id the reference names, or empty for a text of another form
     * @throws NullPointerException if {@code text} is {@code null}
     */
    public static Optional<TypedLink.CatalogLink> reference(String text) {
        Objects.requireNonNull(text, "text");
        return TypedLink.parse(text).value() instanceof TypedLink.CatalogLink link ? Optional.of(link)
                : Optional.empty();
    }
}
