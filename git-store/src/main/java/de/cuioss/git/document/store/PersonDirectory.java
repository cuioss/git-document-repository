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
 * The service interface of the person directory (GDR-STORE-19): pseudonyms, person entries, the person search and
 * profile images.
 * <p>
 * {@link #pseudonym(String, String)}, {@link #entry(String)} and {@link #image(String)} are lookups by key. Every
 * search is {@link #find(PersonQuery)}, the one call of the {@link Finder} every provider is (GDR-STORE-24): the
 * holders of a role in a team, the persons holding a tag, the unbound entries and the entries due for their
 * confirmation are criteria of {@link PersonQuery}.
 * <p>
 * The interface only reads. Writing entries, a first login, binding and erasure are operations of a concrete provider,
 * not of this interface; a provider over the operator's own source of persons writes nothing.
 * <p>
 * Exactly one provider is active, named by {@code directory.persons.provider} (default {@code git}); the author
 * pseudonym of every save comes from it. The key of a person is the pair of an authority and a subject, because a
 * subject is unique only within its authority. What an authority and a subject are is the application's choice.
 * <p>
 * A pseudonym is stable for the same authority and subject as long as its entry exists. Resolving a pseudonym assigns
 * none: a provider that assigns pseudonyms assigns one to an authority and a subject in its own first login, outside
 * this interface. After an erasure, an operation of the provider, the provider no longer returns the person for that
 * pseudonym and resolves it as a {@link PersonEntry.FormerMember}; a later first login with the same authority and
 * subject receives a new pseudonym. The pseudonym itself reveals no link to the erased one; for the provider
 * {@code git} the subject hash in the history of the persons' repository links both until that repository is rotated
 * and the old repository, its clones and its backups are deleted. Outside the provider's own entries, the store writes
 * no data it obtains from the provider into a repository except pseudonyms.
 * <p>
 * Every operation returns a {@link StoreResult}. A detail never carries a name, a subject, an e-mail address or a
 * contact value (GDR-NFR-3).
 * <p>
 * A provider reports every failure it expects, a source that cannot be read included, as a {@link StoreResult}, for
 * example {@link StoreOutcome#UNAVAILABLE}, and throws nothing beyond the {@link NullPointerException} of a
 * {@code null} argument. The store catches nothing around a call of the provider: an exception it throws propagates
 * unchanged to the caller.
 *
 * @since 0.1
 */
public interface PersonDirectory extends Finder<PersonEntry.Member, PersonQuery> {

    /**
     * Returns the id of the provider, the value {@code directory.persons.provider} names it by.
     *
     * @return the id, never blank
     */
    String id();

    /**
     * Returns the pseudonym of an authority and a subject: that of the pair's entry only. It assigns none. A pair
     * without an entry has no pseudonym, also while a first login of the pair is in progress: the provider answers a
     * non-success, which the store passes on with nothing written, so no save is authored under a pseudonym that names
     * no entry in the directory as the provider has read it. The one exception is the provider's own save that writes
     * the pair's entry, the end of its first login, whose author the provider may resolve to the pseudonym that save
     * writes. The rule is as current as the provider's reading when a save resolves its author: a provider that reads
     * a repository answers an erased pseudonym until it has fetched the erasure, and a save of another writer that
     * resolved its author before is authored under it, also when it commits after that fetch.
     *
     * @param authority the authority the subject belongs to
     * @param subject   the subject within that authority
     * @return {@link StoreOutcome#OK} with the pseudonym of the pair's entry, or a non-success, among them that of a
     * pair without an entry
     */
    StoreResult<String> pseudonym(String authority, String subject);

    /**
     * Returns the entry of a pseudonym: a member with name, memberships, contacts, initials, image reference and
     * tags, or a
     * former-member marker with the memberships the provider still knows, possibly none.
     * <p>
     * A caller tells an unknown pseudonym from a provider that cannot answer by the outcome: only the passed-on
     * {@link de.cuioss.git.document.core.GitOutcome#NOT_FOUND} and {@link StoreOutcome#MALFORMED} say that the text
     * names no entry. Every other non-success says nothing about the pseudonym.
     *
     * @param pseudonym the pseudonym
     * @return {@link StoreOutcome#OK} with the entry; the passed-on
     *         {@link de.cuioss.git.document.core.GitOutcome#NOT_FOUND} for a pseudonym without an entry;
     *         {@link StoreOutcome#MALFORMED} for a text outside the provider's form of a pseudonym;
     *         {@link StoreOutcome#UNAVAILABLE} when the provider cannot read its source; or another non-success of a
     *         provider that cannot answer
     */
    StoreResult<PersonEntry> entry(String pseudonym);

    /**
     * Returns the current members that satisfy every criterion of a query, in ascending order of their pseudonyms
     * (GDR-STORE-24). A former member never matches. Each match holds the tags of the person, as the entry
     * {@link #entry(String)} returns does.
     * <p>
     * A provider over the operator's own source maps its own attributes to the criteria. A criterion it cannot
     * evaluate, such as {@link PersonQuery.Binding#UNBOUND} over a source without unbound entries, is
     * {@link StoreOutcome#NOT_SUPPORTED}, never an empty list. No detail names a value of a criterion: a refusal names
     * its position in the query record, such as {@code text} or {@code tags.anyOf[0]} (GDR-NFR-3).
     *
     * @param query the query record
     * @return {@link StoreOutcome#OK} with the matches in ascending order of their pseudonyms, possibly none;
     *         {@link StoreOutcome#MALFORMED} for a malformed or unknown criterion, such as a tag no tag catalog holds
     *         or a blank text; {@link StoreOutcome#UNAVAILABLE} when the provider cannot read its source or a tag
     *         catalog a criterion names; {@link StoreOutcome#NOT_SUPPORTED} for a criterion the provider cannot
     *         evaluate
     * @throws NullPointerException if {@code query} is {@code null}; any other exception of the provider propagates
     *                              unchanged, the store catches none
     */
    @Override
    StoreResult<List<PersonEntry.Member>> find(PersonQuery query);

    /**
     * Returns the profile image of the entry of a pseudonym: the bytes of the image file the entry references, opened
     * as a stream at the tip the provider read its entries from, bounded by the limit of a profile image of the
     * provider. The caller closes the returned content. The entry itself holds the reference only
     * ({@link PersonEntry.Image}), never the bytes.
     * <p>
     * A provider without images answers the passed-on {@link de.cuioss.git.document.core.GitOutcome#NOT_FOUND} for
     * every pseudonym, as it does for an entry without an image and for a pseudonym without an entry; a former member
     * has no image. A provider whose source cannot be read, for instance one that is stale, answers
     * {@link StoreOutcome#UNAVAILABLE}. No detail names a name, a subject or a byte of the image (GDR-NFR-3).
     *
     * @param pseudonym the pseudonym
     * @return {@link StoreOutcome#OK} with the open content of the image; the passed-on
     *         {@link de.cuioss.git.document.core.GitOutcome#NOT_FOUND} for a pseudonym without a current entry, an entry
     *         without an image and a provider without images; {@link StoreOutcome#MALFORMED} for a pseudonym outside
     *         the provider's form; {@link StoreOutcome#UNAVAILABLE} when the provider cannot read its source; or another
     *         non-success of the provider
     * @throws NullPointerException if {@code pseudonym} is {@code null}; any other exception of the provider propagates
     *                              unchanged, the store catches none
     */
    StoreResult<BinaryContent> image(String pseudonym);
}
