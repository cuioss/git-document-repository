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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The path form of a typed link (GDR-STORE-28): the document link {@code <alias>/<kind>/<id>} with its further pairs
 * {@code /<name>/<id>} and the catalog link {@code catalogs/<catalog>/<id>}, each read and printed as the same text, and
 * every malformed form refused as {@link StoreOutcome#MALFORMED} with a detail that names the rule, never the text.
 * <p>
 * The link forms and the rules are the contract and therefore literals; the ids of documents are generated ULIDs.
 */
@DisplayName("TypedLink (GDR-STORE-28)")
class TypedLinkTest {

    private static final String ALIAS_RULE = "link: alias: not of the form [a-z0-9-]+";
    private static final String KIND_RULE = "link: kind: not of the form [a-z0-9-]+";
    private static final String PART_RULE = "link: part: not of the form [a-z0-9-]+";
    private static final String CATALOG_RULE = "link: catalog: not of the form [a-z0-9-]+";
    private static final String ID_RULE = "link: id: not of the form [A-Za-z0-9_-]+";

    private static TypedLink parsed(String text) {
        StoreResult<TypedLink> result = TypedLink.parse(text);
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value());
    }

    @Test
    @DisplayName("GDR-STORE-28: a document link names the alias, the kind and the id, and prints as it was read")
    void documentLink() {
        String id = Ulid.next();
        String text = "register/assessment/" + id;

        var link = assertInstanceOf(TypedLink.DocumentLink.class, parsed(text));

        assertAll("the components",
                () -> assertEquals("register", link.alias(), "alias"),
                () -> assertEquals("assessment", link.kind(), "kind"),
                () -> assertEquals(id, link.id(), "id"),
                () -> assertEquals(List.of(), link.parts(), "no further pair"),
                () -> assertEquals(text, link.text(), "printed as read"));
    }

    @Test
    @DisplayName("GDR-STORE-28: a document link of a numbered entry takes its running number as the id")
    void documentLinkToARunningNumber() {
        var link = assertInstanceOf(TypedLink.DocumentLink.class, parsed("register/risk/R_-042"));

        assertEquals(new TypedLink.DocumentLink("register", "risk", "R_-042"), link, "the running number");
    }

    @Test
    @DisplayName("GDR-STORE-28: a link to a thing inside a document keeps its further pairs in order and prints them")
    void nestedLink() {
        String id = Ulid.next();
        String text = "isms/assessment/" + id + "/practice/sm/finding/F_1";

        var link = assertInstanceOf(TypedLink.DocumentLink.class, parsed(text));

        assertAll("the nested link",
                () -> assertEquals(new TypedLink.DocumentLink("isms", "assessment", id,
                                List.of(new TypedLink.Part("practice", "sm"), new TypedLink.Part("finding", "F_1"))), link,
                        "the document and its pairs"),
                () -> assertEquals(text, link.text(), "printed as read"));
    }

    @Test
    @DisplayName("GDR-STORE-28: a catalog link names the catalog and the id, and prints as it was read")
    void catalogLink() {
        var link = parsed("catalogs/team/payments");

        assertAll("the catalog entry",
                () -> assertEquals(new TypedLink.CatalogLink("team", "payments"), link, "catalog and id"),
                () -> assertEquals("catalogs/team/payments", link.text(), "printed as read"));
    }

    static Stream<Arguments> malformed() {
        return Stream.of(
                Arguments.of("", TypedLink.NEITHER_FORM),
                Arguments.of("payments", TypedLink.NEITHER_FORM),
                Arguments.of("team/payments", TypedLink.NEITHER_FORM),
                Arguments.of("team:payments", TypedLink.NEITHER_FORM),
                Arguments.of("register:risk/R-042", TypedLink.NEITHER_FORM),
                Arguments.of("catalogs/team", TypedLink.NEITHER_FORM),
                Arguments.of("catalogs/team/payments/role/lead", TypedLink.NEITHER_FORM),
                Arguments.of("catalogs/team/payments/", TypedLink.NEITHER_FORM),
                Arguments.of("register/risk/R-042/v1", TypedLink.NEITHER_FORM),
                Arguments.of("register/risk/R-042/", TypedLink.NEITHER_FORM),
                Arguments.of("catalogs//payments", CATALOG_RULE),
                Arguments.of("catalogs/Team/payments", CATALOG_RULE),
                Arguments.of("catalogs/te am/payments", CATALOG_RULE),
                Arguments.of("catalogs/team/", ID_RULE),
                Arguments.of("catalogs/team/pay ments", ID_RULE),
                Arguments.of("catalogs/team/payments#part", ID_RULE),
                Arguments.of("catalogs/team/pay.ments", ID_RULE),
                Arguments.of("catalogs/team/pay:ments", ID_RULE),
                Arguments.of("catalogs/team/pay\u0007ments", ID_RULE),
                Arguments.of("/risk/R-042", ALIAS_RULE),
                Arguments.of("Register/risk/R-042", ALIAS_RULE),
                Arguments.of("register:x/risk/R-042", ALIAS_RULE),
                Arguments.of("register//R-042", KIND_RULE),
                Arguments.of("register/Risk/R-042", KIND_RULE),
                Arguments.of("register/ri.sk/R-042", KIND_RULE),
                Arguments.of("register/risk/", ID_RULE),
                Arguments.of("register/risk/R-042#part", ID_RULE),
                Arguments.of("register/risk/R\t042", ID_RULE),
                Arguments.of("register/risk/R-042/Practice/sm", PART_RULE),
                Arguments.of("register/risk/R-042//sm", PART_RULE),
                Arguments.of("register/risk/R-042/practice/", ID_RULE),
                Arguments.of("register/risk/R-042/practice/s.m", ID_RULE));
    }

    @ParameterizedTest(name = "rule: {1}")
    @MethodSource("malformed")
    @DisplayName("GDR-STORE-28: a text of neither form is MALFORMED, the detail naming the rule and never the text")
    void malformedRefused(String text, String rule) {
        StoreResult<TypedLink> result = TypedLink.parse(text);

        assertAll("refused",
                () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), "malformed"),
                () -> assertEquals(rule, result.detail(), "the rule"),
                () -> assertNull(result.value(), "no link"));
        if (!text.isEmpty()) {
            assertFalse(Objects.requireNonNull(result.detail()).contains(text), "the text is not in the detail");
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"register:risk/R-042", "register:risk/R-042#part", "team:payments"})
    @DisplayName("GDR-STORE-28: a text of the form with a colon is no link")
    void colonFormRefused(String text) {
        assertEquals(StoreOutcome.MALFORMED, TypedLink.parse(text).outcome(), "malformed");
    }

    @Test
    @DisplayName("GDR-STORE-28: a link built directly checks its components, naming the rule only")
    void constructorsCheckComponents() {
        var document = assertThrows(IllegalArgumentException.class,
                () -> new TypedLink.DocumentLink("register", "risk", "R/042"));
        var reserved = assertThrows(IllegalArgumentException.class,
                () -> new TypedLink.DocumentLink(TypedLink.CATALOGS, "risk", "R-042"));
        var kind = assertThrows(IllegalArgumentException.class,
                () -> new TypedLink.DocumentLink("register", "Risk", "R-042"));
        var alias = assertThrows(IllegalArgumentException.class,
                () -> new TypedLink.DocumentLink("Register", "risk", "R-042"));
        var catalog = assertThrows(IllegalArgumentException.class, () -> new TypedLink.CatalogLink("team", ""));
        var catalogName = assertThrows(IllegalArgumentException.class, () -> new TypedLink.CatalogLink("Team", "a"));
        var part = assertThrows(IllegalArgumentException.class, () -> new TypedLink.Part("Practice", "sm"));
        var partId = assertThrows(IllegalArgumentException.class, () -> new TypedLink.Part("practice", "s/m"));

        assertAll("the rules",
                () -> assertEquals(ID_RULE, document.getMessage(), "document id"),
                () -> assertEquals("link: alias: the reserved name catalogs", reserved.getMessage(), "reserved alias"),
                () -> assertEquals(KIND_RULE, kind.getMessage(), "kind"),
                () -> assertEquals(ALIAS_RULE, alias.getMessage(), "alias"),
                () -> assertEquals(ID_RULE, catalog.getMessage(), "catalog id"),
                () -> assertEquals(CATALOG_RULE, catalogName.getMessage(), "catalog name"),
                () -> assertEquals(PART_RULE, part.getMessage(), "part name"),
                () -> assertEquals(ID_RULE, partId.getMessage(), "part id"));
    }

    @Test
    @DisplayName("GDR-STORE-28: the parts of a link cannot be changed")
    void partsUnmodifiable() {
        var link = new TypedLink.DocumentLink("register", "risk", "R-042", List.of(new TypedLink.Part("note", "1")));
        var parts = link.parts();
        var further = new TypedLink.Part("note", "2");

        assertThrows(UnsupportedOperationException.class, () -> parts.add(further));
    }

    @Test
    @DisplayName("GDR-STORE-28: parse refuses a null text")
    void nullRefused() {
        String text = nothing();

        assertThrows(NullPointerException.class, () -> TypedLink.parse(text));
    }

    /** A {@code null} typed as a non-null text, without a cast. */
    private static <T> @Nullable T nothing() {
        return null;
    }
}
