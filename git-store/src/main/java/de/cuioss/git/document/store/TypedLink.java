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
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * A typed link (GDR-STORE-28): the value that names a document, a thing inside a document or an entry of a catalog,
 * for the modules above the store. {@code git-forms} holds one in every field its schema marks with
 * {@code "format": "gdr-link"} (GDR-FORMS-8), and {@code git-messaging} names the document of a message by one.
 * <p>
 * A link is a path of segments separated by {@code /}, in one of two forms:
 * <ul>
 * <li>a {@link DocumentLink}, {@code <alias>/<kind>/<id>}, for example {@code register/risk/R-042}: the document or
 * entry {@code <id>} of the kind {@code <kind>} of the logical alias {@code <alias>} (GDR-STORE-30). Any number of
 * further pairs {@code /<name>/<id>} may follow and name a thing inside the document, for example
 * {@code isms/assessment/01JH0000000000000000000000/practice/sm}; they are kept in their order as the
 * {@link DocumentLink#parts() parts} of the link and never interpreted;</li>
 * <li>a {@link CatalogLink}, {@code catalogs/<catalog>/<id>}, for example {@code catalogs/team/payments}: the entry
 * {@code <id>} of a catalog, which the catalog resolver of {@code git-forms} resolves. A tag is the text of such a
 * link (GDR-STORE-23).</li>
 * </ul>
 * The two forms are told apart by the first segment: {@value #CATALOGS} is no alias of the registry
 * ({@link RepositoryRegistry}), so a text that starts with it is a catalog link or malformed. A document link has an
 * odd number of segments, at least three; a catalog link has exactly three. Each segment is checked against the name
 * rules of the store and of the kind configuration of {@code git-forms}: an alias, a kind, a catalog and the name of a
 * part are of the form {@code [a-z0-9-]+}, as a repository alias, a kind id and a collection are; an id is of the form
 * {@code [A-Za-z0-9_-]+}, which holds every ULID and every running number of a numbering of {@code git-forms}. So a link
 * has no empty segment, no {@code #}, no {@code :} and no control character, and the id of a file of a
 * {@link DocumentCollection.Kind#PER_KEY} collection, which holds a slash, is no id of a link.
 * <p>
 * {@link #text()} prints a link in the form {@link #parse(String)} reads, so a link read and printed is the text it was
 * read from. A link text is data of the document: {@link #parse(String)} names the rule a text breaks, never the text,
 * and a caller treats a link and its components as data and never logs them (GDR-NFR-3).
 *
 * @since 0.1
 */
public sealed interface TypedLink permits TypedLink.DocumentLink, TypedLink.CatalogLink {

    /** The form of an alias, a kind, a catalog and the name of a part: lower-case letters, digits and hyphens. */
    Pattern NAME = Pattern.compile("[a-z0-9-]+");

    /** The form of an id: letters, digits, underscores and hyphens. */
    Pattern ID = Pattern.compile("[A-Za-z0-9_-]+");

    /** The first segment of a catalog link, which no alias of the registry may be. */
    String CATALOGS = "catalogs";

    /** The detail of a text of neither form. */
    String NEITHER_FORM = "link: not of the form <alias>/<kind>/<id>[/<name>/<id>]... or catalogs/<catalog>/<id>";

    /**
     * Parses the text of a link field.
     *
     * @param text the text
     * @return {@link StoreOutcome#OK} with the {@link DocumentLink} or the {@link CatalogLink}; or
     *         {@link StoreOutcome#MALFORMED} for a text of neither form, the detail naming the rule it breaks
     *         ({@code link: kind: not of the form [a-z0-9-]+}), never the text
     * @throws NullPointerException if {@code text} is {@code null}
     */
    static StoreResult<TypedLink> parse(String text) {
        Objects.requireNonNull(text, "text");
        // the limit keeps a trailing empty segment, which is then refused as one
        String[] segments = text.split("/", -1);
        if (segments.length < 3) {
            return StoreResult.of(StoreOutcome.MALFORMED, NEITHER_FORM);
        }
        if (CATALOGS.equals(segments[0])) {
            if (segments.length != 3) {
                return StoreResult.of(StoreOutcome.MALFORMED, NEITHER_FORM);
            }
            Optional<String> refused = catalogRefusal(segments[1], segments[2]);
            return refused.<StoreResult<TypedLink>>map(detail -> StoreResult.of(StoreOutcome.MALFORMED, detail))
                    .orElseGet(() -> StoreResult.ok(new CatalogLink(segments[1], segments[2])));
        }
        if (segments.length % 2 == 0) {
            return StoreResult.of(StoreOutcome.MALFORMED, NEITHER_FORM);
        }
        List<Part> parts = new ArrayList<>();
        for (int index = 3; index < segments.length; index += 2) {
            Optional<String> refused = partRefusal(segments[index], segments[index + 1]);
            if (refused.isPresent()) {
                return StoreResult.of(StoreOutcome.MALFORMED, refused.get());
            }
            parts.add(new Part(segments[index], segments[index + 1]));
        }
        Optional<String> refused = documentRefusal(segments[0], segments[1], segments[2]);
        return refused.<StoreResult<TypedLink>>map(detail -> StoreResult.of(StoreOutcome.MALFORMED, detail))
                .orElseGet(() -> StoreResult.ok(new DocumentLink(segments[0], segments[1], segments[2], parts)));
    }

    /**
     * Prints the link in the form {@link #parse(String)} reads.
     *
     * @return the text of the link, which is data of its document and never logged
     */
    String text();

    /** The rule a catalog link breaks, or empty. */
    private static Optional<String> catalogRefusal(String catalog, String id) {
        if (!NAME.matcher(catalog).matches()) {
            return Optional.of("link: catalog: not of the form " + NAME.pattern());
        }
        return idRefusal(id);
    }

    /** The rule a document link breaks in its first three segments, or empty. */
    private static Optional<String> documentRefusal(String alias, String kind, String id) {
        if (!NAME.matcher(alias).matches()) {
            return Optional.of("link: alias: not of the form " + NAME.pattern());
        }
        if (CATALOGS.equals(alias)) {
            return Optional.of("link: alias: the reserved name " + CATALOGS);
        }
        if (!NAME.matcher(kind).matches()) {
            return Optional.of("link: kind: not of the form " + NAME.pattern());
        }
        return idRefusal(id);
    }

    /** The rule a part breaks, or empty. */
    private static Optional<String> partRefusal(String name, String id) {
        if (!NAME.matcher(name).matches()) {
            return Optional.of("link: part: not of the form " + NAME.pattern());
        }
        return idRefusal(id);
    }

    private static Optional<String> idRefusal(String id) {
        return ID.matcher(id).matches() ? Optional.empty()
                : Optional.of("link: id: not of the form " + ID.pattern());
    }

    /**
     * One pair {@code <name>/<id>} after the document of a link: a thing inside the document, which the library keeps
     * and never interprets.
     *
     * @param name what the thing is, of the form {@code [a-z0-9-]+}
     * @param id   the id of the thing, of the form {@code [A-Za-z0-9_-]+}
     * @since 0.1
     */
    record Part(String name, String id) {

        /**
         * Checks the components.
         *
         * @param name the name
         * @param id   the id
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if a component breaks its rule; the message names the rule only
         */
        public Part {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(id, "id");
            partRefusal(name, id).ifPresent(detail -> {
                throw new IllegalArgumentException(detail);
            });
        }
    }

    /**
     * A link to a document or entry of a kind, or to a thing inside it,
     * {@code <alias>/<kind>/<id>[/<name>/<id>]...}.
     *
     * @param alias the logical alias, of the form {@code [a-z0-9-]+} and not {@value TypedLink#CATALOGS}
     * @param kind  the id of the kind, of the form {@code [a-z0-9-]+}
     * @param id    the id of the document or entry, of the form {@code [A-Za-z0-9_-]+}
     * @param parts the pairs after the document, in their order, kept and never interpreted; empty for a link to the
     *              document itself
     * @since 0.1
     */
    record DocumentLink(String alias, String kind, String id, List<Part> parts) implements TypedLink {

        /**
         * Checks the components.
         *
         * @param alias the alias
         * @param kind  the kind
         * @param id    the id
         * @param parts the parts
         * @throws NullPointerException     if a component or a part is {@code null}
         * @throws IllegalArgumentException if a component breaks its rule; the message names the rule only
         */
        public DocumentLink {
            Objects.requireNonNull(alias, "alias");
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(id, "id");
            parts = List.copyOf(parts);
            documentRefusal(alias, kind, id).ifPresent(detail -> {
                throw new IllegalArgumentException(detail);
            });
        }

        /**
         * Creates a link to a document or entry itself.
         *
         * @param alias the alias
         * @param kind  the kind
         * @param id    the id
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if a component breaks its rule; the message names the rule only
         */
        public DocumentLink(String alias, String kind, String id) {
            this(alias, kind, id, List.of());
        }

        @Override
        public String text() {
            var text = new StringBuilder(alias).append('/').append(kind).append('/').append(id);
            for (Part part : parts) {
                text.append('/').append(part.name()).append('/').append(part.id());
            }
            return text.toString();
        }
    }

    /**
     * A link to an entry of a catalog, {@code catalogs/<catalog>/<id>}.
     *
     * @param catalog the name of the catalog, of the form {@code [a-z0-9-]+}
     * @param id      the id of the entry, of the form {@code [A-Za-z0-9_-]+}
     * @since 0.1
     */
    record CatalogLink(String catalog, String id) implements TypedLink {

        /**
         * Checks the components.
         *
         * @param catalog the catalog
         * @param id      the id
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if a component breaks its rule; the message names the rule only
         */
        public CatalogLink {
            Objects.requireNonNull(catalog, "catalog");
            Objects.requireNonNull(id, "id");
            catalogRefusal(catalog, id).ifPresent(detail -> {
                throw new IllegalArgumentException(detail);
            });
        }

        @Override
        public String text() {
            return CATALOGS + "/" + catalog + "/" + id;
        }
    }
}
