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
package de.cuioss.git.document.messaging;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TypedLink;
import de.cuioss.git.document.store.TypedLink.DocumentLink;

/**
 * The link template of {@code messaging.link-template} (GDR-MSG-4): a text such as
 * {@code https://app.example/{alias}/{kind}/{id}}, whose placeholders {@value #ALIAS}, {@value #KIND} and {@value #ID}
 * take the parts of the typed link of a document.
 * <p>
 * A template is accepted when every link it gives is an absolute link, so {@link #fill(DocumentLink)} never fails:
 * <ul>
 * <li>it holds {@value #ID}, without which no link names a document; {@value #ALIAS} and {@value #KIND} are
 * optional;</li>
 * <li>filled, it is a hierarchical URI with a scheme and without user information;</li>
 * <li>every percent sign of its text starts an escape of two hexadecimal digits, so no part of a link completes or
 * changes an escape;</li>
 * <li>its placeholders lie in the path, the query or the fragment. There every character of an alias, a kind and an id
 * ({@code [A-Za-z0-9_-]}) is valid, so no part of a link needs encoding.</li>
 * </ul>
 * The optional placeholder {@value #PARTS} takes the pairs a typed link holds after its document, each as
 * {@code /<name>/<id>} and all in their order, and the empty text for a link to the document itself; a template without
 * it leaves the pairs out of the filled link. Every refusal is {@link StoreOutcome#MALFORMED} with a
 * detail naming the key and the rule, never the template.
 */
final class LinkTemplate {

    /** The placeholder of the alias of the repository. */
    static final String ALIAS = "{alias}";

    /** The placeholder of the id of the kind. */
    static final String KIND = "{kind}";

    /** The placeholder of the id of the document. */
    static final String ID = "{id}";

    /** The placeholder of the pairs after the document, each {@code /<name>/<id>}. */
    static final String PARTS = "{parts}";

    /** The detail of a template without the placeholder of the id. */
    static final String NO_ID = MessagingConfiguration.KEY_LINK_TEMPLATE + ": no placeholder " + ID;

    /** The detail of a template that gives no absolute link. */
    static final String NOT_ABSOLUTE = MessagingConfiguration.KEY_LINK_TEMPLATE + ": not an absolute link";

    /** The detail of a template with user information. */
    static final String USER_INFORMATION = MessagingConfiguration.KEY_LINK_TEMPLATE + ": user information";

    /** The detail of a template with a placeholder in its scheme or its authority. */
    static final String PLACEHOLDER_MISPLACED = MessagingConfiguration.KEY_LINK_TEMPLATE
            + ": a placeholder outside path, query and fragment";

    /** The detail of a template with a percent sign that starts no escape of two hexadecimal digits. */
    static final String INCOMPLETE_ESCAPE = MessagingConfiguration.KEY_LINK_TEMPLATE
            + ": a percent sign without two hexadecimal digits";

    private static final Pattern PERCENT_WITHOUT_ESCAPE = Pattern.compile("%(?![0-9A-Fa-f]{2})");

    private final String template;

    private LinkTemplate(String template) {
        this.template = template;
    }

    /**
     * Reads a template.
     *
     * @param template the configured text
     * @return {@link StoreOutcome#OK} with the template, or {@link StoreOutcome#MALFORMED} naming the rule it breaks
     * @throws NullPointerException if {@code template} is {@code null}
     */
    static StoreResult<LinkTemplate> of(String template) {
        Objects.requireNonNull(template, "template");
        if (!template.contains(ID)) {
            return StoreResult.of(StoreOutcome.MALFORMED, NO_ID);
        }
        // an escape a placeholder would complete parses with one filling and fails or changes with another
        if (PERCENT_WITHOUT_ESCAPE.matcher(template).find()) {
            return StoreResult.of(StoreOutcome.MALFORMED, INCOMPLETE_ESCAPE);
        }
        // two fillings that differ in every part: a scheme or an authority that differs between them holds a placeholder
        URI first;
        URI second;
        try {
            first = new URI(fill(template, new DocumentLink("a-0", "k-0", "A_z-0")));
            second = new URI(fill(template, new DocumentLink("b-1", "l-1", "B_y-1",
                    List.of(new TypedLink.Part("p-1", "C_x-2")))));
        } catch (URISyntaxException _) {
            return StoreResult.of(StoreOutcome.MALFORMED, NOT_ABSOLUTE);
        }
        if (!first.isAbsolute() || first.isOpaque()) {
            return StoreResult.of(StoreOutcome.MALFORMED, NOT_ABSOLUTE);
        }
        if (!first.getScheme().equals(second.getScheme())
                || !Objects.equals(first.getRawAuthority(), second.getRawAuthority())) {
            return StoreResult.of(StoreOutcome.MALFORMED, PLACEHOLDER_MISPLACED);
        }
        if (first.getRawAuthority() != null && first.getRawAuthority().contains("@")) {
            return StoreResult.of(StoreOutcome.MALFORMED, USER_INFORMATION);
        }
        return StoreResult.ok(new LinkTemplate(template));
    }

    /**
     * Fills the template with the segments of a typed link.
     *
     * @param link the typed link of a document
     * @return the absolute link
     */
    URI fill(DocumentLink link) {
        return URI.create(fill(template, link));
    }

    private static String fill(String template, DocumentLink link) {
        var parts = new StringBuilder();
        for (TypedLink.Part part : link.parts()) {
            parts.append('/').append(part.name()).append('/').append(part.id());
        }
        return template.replace(ALIAS, link.alias()).replace(KIND, link.kind()).replace(ID, link.id())
                .replace(PARTS, parts);
    }
}
