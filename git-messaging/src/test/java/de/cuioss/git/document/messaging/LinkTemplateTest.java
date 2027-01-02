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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TypedLink;
import de.cuioss.git.document.store.TypedLink.DocumentLink;
import de.cuioss.git.document.store.Ulid;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The link template of {@code messaging.link-template} (GDR-MSG-4): a template is accepted only when every link it
 * gives is absolute, and it is filled from the parts of a typed link.
 * <p>
 * The templates and the rules are the contract and therefore literals; the ids of documents are generated ULIDs.
 */
@DisplayName("LinkTemplate (GDR-MSG-4)")
class LinkTemplateTest {

    private static LinkTemplate template(String text) {
        StoreResult<LinkTemplate> result = LinkTemplate.of(text);
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value());
    }

    static Stream<Arguments> accepted() {
        return Stream.of(
                Arguments.of("https://app.example/{alias}/{kind}/{id}", "https://app.example/register/note/%s"),
                Arguments.of("https://app.example/open?document={id}&kind={kind}",
                        "https://app.example/open?document=%s&kind=note"),
                Arguments.of("https://app.example:8443/#/{alias}/{id}", "https://app.example:8443/#/register/%s"),
                Arguments.of("app://documents/{id}", "app://documents/%s"),
                Arguments.of("app:/documents/{kind}/{id}", "app:/documents/note/%s"),
                Arguments.of("https://app.example/a%20b/{id}?q=%C3%A4", "https://app.example/a%%20b/%s?q=%%C3%%A4"),
                Arguments.of("https://app.example/{id}/{id}", "https://app.example/%1$s/%1$s"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("accepted")
    @DisplayName("GDR-MSG-4: a template is filled from the alias, the kind and the id of the typed link")
    void fillsTemplate(String text, String expected) {
        String id = Ulid.next();

        URI link = template(text).fill(new DocumentLink("register", "note", id));

        assertAll("the filled link",
                () -> assertEquals(URI.create(expected.formatted(id)), link, "every placeholder is replaced"),
                () -> assertTrue(link.isAbsolute(), "the link is absolute"));
    }

    @Test
    @DisplayName("GDR-MSG-4: the placeholder parts takes the pairs after the document, and nothing for a link without")
    void fillsParts() {
        var template = template("https://app.example/{alias}/{kind}/{id}{parts}?view=full");
        var nested = new DocumentLink("register", "note", "N-0042",
                List.of(new TypedLink.Part("practice", "sm"), new TypedLink.Part("finding", "F_1")));

        assertAll("the filled links",
                () -> assertEquals(URI.create("https://app.example/register/note/N-0042/practice/sm/finding/F_1?view=full"),
                        template.fill(nested), "the pairs in their order"),
                () -> assertEquals(URI.create("https://app.example/register/note/N-0042?view=full"),
                        template.fill(new DocumentLink("register", "note", "N-0042")), "a link to the document"));
    }

    @Test
    @DisplayName("GDR-MSG-4: a template without the placeholder parts leaves the pairs out of the filled link")
    void leavesPartsOut() {
        URI link = template("https://app.example/{alias}/{kind}/{id}").fill(new DocumentLink("register", "note",
                "N-0042", List.of(new TypedLink.Part("section", "2"))));

        assertEquals(URI.create("https://app.example/register/note/N-0042"), link, "the document only");
    }

    @Test
    @DisplayName("GDR-MSG-4: a host with an underscore, which URI.getHost() does not name, is a host")
    void acceptsAHostWithAnUnderscore() {
        URI link = template("https://audit_app:8443/{id}").fill(new DocumentLink("register", "note", "N-0042"));

        assertEquals(URI.create("https://audit_app:8443/N-0042"), link, "the link names its host");
    }

    static Stream<Arguments> refused() {
        return Stream.of(
                Arguments.of("https://app.example/{alias}/{kind}", LinkTemplate.NO_ID),
                Arguments.of("/{alias}/{kind}/{id}", LinkTemplate.NOT_ABSOLUTE),
                Arguments.of("app.example/{id}", LinkTemplate.NOT_ABSOLUTE),
                Arguments.of("mailto:{id}", LinkTemplate.NOT_ABSOLUTE),
                Arguments.of("https://app.example/{id}/{version}", LinkTemplate.NOT_ABSOLUTE),
                Arguments.of("https://app.example/a b/{id}", LinkTemplate.NOT_ABSOLUTE),
                Arguments.of("https://app.example/%4{id}", LinkTemplate.INCOMPLETE_ESCAPE),
                Arguments.of("https://app.example/%E{alias}/{id}", LinkTemplate.INCOMPLETE_ESCAPE),
                Arguments.of("https://app.example/%{kind}/{id}", LinkTemplate.INCOMPLETE_ESCAPE),
                Arguments.of("https://app.example/{id}?done=100%", LinkTemplate.INCOMPLETE_ESCAPE),
                Arguments.of("https://app.example/%zz/{id}", LinkTemplate.INCOMPLETE_ESCAPE),
                Arguments.of("https://{alias}.example/{id}", LinkTemplate.PLACEHOLDER_MISPLACED),
                Arguments.of("{kind}://app.example/{id}", LinkTemplate.PLACEHOLDER_MISPLACED),
                Arguments.of("ht{parts}tps://app.example/{id}", LinkTemplate.PLACEHOLDER_MISPLACED),
                Arguments.of("https://app.example/{parts}", LinkTemplate.NO_ID),
                Arguments.of("https:/app.example/{id}", "messaging.link-template: no host"),
                Arguments.of("HTTP:/app.example/{id}", "messaging.link-template: no host"),
                Arguments.of("https:///app.example/{id}", "messaging.link-template: no host"),
                Arguments.of("https://:8443/{id}", "messaging.link-template: no host"),
                Arguments.of("javascript://%0aopen('{id}')", "messaging.link-template: a scheme that carries content"),
                Arguments.of("JavaScript:/{id}", "messaging.link-template: a scheme that carries content"),
                Arguments.of("https://user:secret@app.example/{id}", "messaging.link-template: user information"));
    }

    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("refused")
    @DisplayName("GDR-MSG-4: a template that gives no absolute link is MALFORMED, the detail naming the rule only")
    void refusesTemplate(String text, String rule) {
        StoreResult<LinkTemplate> result = LinkTemplate.of(text);

        assertAll("refused",
                () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), "malformed"),
                () -> assertEquals(rule, result.detail(), "the rule"),
                () -> assertNull(result.value(), "no template"),
                () -> assertFalse(Objects.requireNonNull(result.detail()).contains(text), "the template is not named"));
    }

    @Test
    @DisplayName("a null template is refused with a NullPointerException")
    void refusesNull() {
        String text = nothing();

        assertThrows(NullPointerException.class, () -> LinkTemplate.of(text));
    }

    /** A {@code null} typed as a non-null text, without a cast. */
    private static <T> @Nullable T nothing() {
        return null;
    }
}
