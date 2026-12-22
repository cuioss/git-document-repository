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

import java.time.LocalDate;
import java.util.Objects;
import java.util.Set;


import org.jspecify.annotations.Nullable;

/**
 * The query record of the person search (GDR-STORE-24), the {@link Finder} every {@link PersonDirectory} is. A match
 * is a current member, never a former one, and satisfies every criterion the record sets; {@link #all()} sets none.
 * <ul>
 * <li>{@code anyMembership}: the person holds at least one of the memberships, pairs of team and role. A membership
 * matches its named team only; {@code includeSubTeams} widens each to every team whose chain of parents reaches the
 * named one. An empty set restricts nothing.</li>
 * <li>{@code tags}: the tags the person holds satisfy the {@link TagCriteria}.</li>
 * <li>{@code text}: the name or the initials of the person contain the text, a prefix included, ignoring case and
 * diacritics. The provider sets the greatest length it accepts; {@code null} restricts nothing.</li>
 * <li>{@code binding}: the entry is bound to a login, is not, or either.</li>
 * <li>{@code confirmedBefore}: the entry is bound and was last confirmed before the date, so it is due for its
 * confirmation; {@code null} restricts nothing.</li>
 * </ul>
 * The record holds the criteria as given and checks only that none but {@code text} and {@code confirmedBefore} is
 * {@code null}. A provider refuses a criterion that is malformed or unknown as {@link StoreOutcome#MALFORMED}, naming
 * its position ({@code text}, {@code tags.anyOf[0]}) and never its value, and answers one it cannot evaluate, such as
 * {@link Binding#UNBOUND} over a source without unbound entries, as {@link StoreOutcome#NOT_SUPPORTED}.
 * <p>
 * The text may be personal data: no rendering of the record carries it (GDR-NFR-3).
 *
 * @param anyMembership   the memberships a match holds at least one of, possibly none
 * @param includeSubTeams whether a membership also matches the teams below its team
 * @param tags            the tag criteria
 * @param text            the text the name or the initials contain, or {@code null}
 * @param binding         whether a match is bound
 * @param confirmedBefore the date a match was last confirmed before, or {@code null}
 * @since 0.1
 */
public record PersonQuery(Set<Membership> anyMembership, boolean includeSubTeams, TagCriteria tags,
@Nullable String text, Binding binding, @Nullable LocalDate confirmedBefore) {

    private static final PersonQuery ALL = new PersonQuery(Set.of(), false, TagCriteria.none(), null, Binding.ANY,
            null);

    /**
     * Checks the components and copies the memberships immutably.
     *
     * @param anyMembership   the memberships
     * @param includeSubTeams whether the teams below count
     * @param tags            the tag criteria
     * @param text            the text, or {@code null}
     * @param binding         the binding
     * @param confirmedBefore the date, or {@code null}
     * @throws NullPointerException if {@code anyMembership}, a membership, {@code tags} or {@code binding} is
     *                              {@code null}
     */
    public PersonQuery {
        anyMembership = Set.copyOf(Objects.requireNonNull(anyMembership, "anyMembership"));
        Objects.requireNonNull(tags, "tags");
        Objects.requireNonNull(binding, "binding");
    }

    /**
     * Returns the query without a criterion: every current member matches.
     *
     * @return the query
     */
    public static PersonQuery all() {
        return ALL;
    }

    /**
     * Returns the query of the persons whose tags satisfy the criteria.
     *
     * @param tags the tag criteria
     * @return the query
     * @throws NullPointerException if {@code tags} is {@code null}
     */
    public static PersonQuery tags(TagCriteria tags) {
        return ALL.withTags(tags);
    }

    /**
     * Returns the query of the persons holding at least one of the memberships.
     *
     * @param memberships the memberships
     * @return the query
     * @throws NullPointerException if {@code memberships} or a membership is {@code null}
     */
    public static PersonQuery anyMembership(Set<Membership> memberships) {
        return ALL.withAnyMembership(memberships);
    }

    /**
     * Returns the query of the persons whose name or initials contain the text.
     *
     * @param text the text
     * @return the query
     * @throws NullPointerException if {@code text} is {@code null}
     */
    public static PersonQuery text(String text) {
        return ALL.withText(text);
    }

    /**
     * Returns the query of the bound entries last confirmed before the date.
     *
     * @param date the date
     * @return the query
     * @throws NullPointerException if {@code date} is {@code null}
     */
    public static PersonQuery confirmedBefore(LocalDate date) {
        return ALL.withConfirmedBefore(date);
    }

    /**
     * Returns this query with the memberships a match holds at least one of.
     *
     * @param memberships the memberships
     * @return the query
     * @throws NullPointerException if {@code memberships} or a membership is {@code null}
     */
    public PersonQuery withAnyMembership(Set<Membership> memberships) {
        return new PersonQuery(memberships, includeSubTeams, tags, text, binding, confirmedBefore);
    }

    /**
     * Returns this query with every membership also matching the teams below its team.
     *
     * @return the query
     */
    public PersonQuery withSubTeams() {
        return new PersonQuery(anyMembership, true, tags, text, binding, confirmedBefore);
    }

    /**
     * Returns this query with the tag criteria.
     *
     * @param criteria the tag criteria
     * @return the query
     * @throws NullPointerException if {@code criteria} is {@code null}
     */
    public PersonQuery withTags(TagCriteria criteria) {
        return new PersonQuery(anyMembership, includeSubTeams, criteria, text, binding, confirmedBefore);
    }

    /**
     * Returns this query with the text the name or the initials contain.
     *
     * @param contained the text
     * @return the query
     * @throws NullPointerException if {@code contained} is {@code null}
     */
    public PersonQuery withText(String contained) {
        return new PersonQuery(anyMembership, includeSubTeams, tags, Objects.requireNonNull(contained, "text"),
                binding, confirmedBefore);
    }

    /**
     * Returns this query with whether a match is bound.
     *
     * @param bound the binding
     * @return the query
     * @throws NullPointerException if {@code bound} is {@code null}
     */
    public PersonQuery withBinding(Binding bound) {
        return new PersonQuery(anyMembership, includeSubTeams, tags, text, bound, confirmedBefore);
    }

    /**
     * Returns this query with the date a match was last confirmed before.
     *
     * @param date the date
     * @return the query
     * @throws NullPointerException if {@code date} is {@code null}
     */
    public PersonQuery withConfirmedBefore(LocalDate date) {
        return new PersonQuery(anyMembership, includeSubTeams, tags, text, binding,
                Objects.requireNonNull(date, "date"));
    }

    /**
     * Renders the criteria without the text, which may be a name (GDR-NFR-3): only whether one is set.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "PersonQuery[anyMembership=" + anyMembership + ", includeSubTeams=" + includeSubTeams + ", tags="
                + tags + ", text=" + (text == null ? "none" : "set") + ", binding=" + binding + ", confirmedBefore="
                + confirmedBefore + "]";
    }

    /**
     * Whether a match is bound to a login.
     *
     * @since 0.1
     */
    public enum Binding {

        /** Bound and unbound entries. */
        ANY,

        /** The entries bound to a login. */
        BOUND,

        /** The entries no login is bound to yet, such as prefilled ones. */
        UNBOUND
    }
}
