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

import static de.cuioss.git.document.forms.DocumentTransitionsTest.ATTESTATION;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.COLLECTION;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.bytes;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.TagCriteria;
import de.cuioss.git.document.store.TypedLink;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The tag fields of GDR-FORMS-10 and the link fields restricted to named catalogs of GDR-FORMS-12, checked by a save
 * through {@link DocumentTransitions} over a {@code git-testing} local remote and the catalogs of
 * {@link TestCatalogs}. A tag of a catalog that does not apply to documents, a second tag of a catalog of the
 * cardinality {@code one}, an unknown tag and a newly assigned retired tag are each a result naming the field and
 * never the value, with nothing saved; a retired tag or link target the document already holds stays; a link of a
 * restricted field is accepted when its target is an entry of one of the named catalogs; a catalog that cannot be
 * read refuses the save as {@code UNAVAILABLE}. The schema keyword {@code gdr-catalogs} is checked when the schema is
 * read. A document tagged by a save is found by one {@code find} of the document search (GDR-FORMS-11).
 * <p>
 * The schema, the catalogs and the references are literals, being the contract; the keys are generated ULIDs.
 */
@DisplayName("Tag fields and restricted link fields checked on save (GDR-FORMS-10, GDR-FORMS-12)")
class CatalogFieldCheckTest {

    /**
     * The schema of the item: the tag fields {@code labels} (an array of tags), {@code marks} (the format on the
     * array) and {@code priority}, the link field {@code team} restricted to one catalog, {@code contact} restricted
     * to two, the lists of links {@code teams} (the format on the array) and {@code contacts} (on its items), each
     * restricted, and the unrestricted link field {@code related}.
     */
    static final String SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"title": {"type": "string"}, "owner": {"type": "string"},
                            "labels": {"type": "array", "items": {"type": "string", "format": "gdr-tag"}},
                            "marks": {"type": "array", "format": "gdr-tag", "items": {"type": "string"}},
                            "priority": {"type": "string", "format": "gdr-tag"},
                            "team": {"type": "string", "format": "gdr-link", "gdr-catalogs": ["team"]},
                            "contact": {"type": "string", "format": "gdr-link", "gdr-catalogs": ["team", "role"]},
                            "teams": {"type": "array", "format": "gdr-link", "gdr-catalogs": ["team"],
                                      "items": {"type": "string"}},
                            "contacts": {"type": "array", "items": {"type": "string", "format": "gdr-link",
                                                                    "gdr-catalogs": ["team", "role"]}},
                            "related": {"type": "string", "format": "gdr-link"}},
             "required": ["title", "owner"]}
            """;

    /** A workflow whose two saves alternate, so that a document is saved again and again. */
    private static final String WORKFLOW = """
            start draft

            state draft
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> draft
                link next submit [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review

            state review
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review
                link next rework [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> draft
            """;

    @TempDir
    Path temp;

    /** A template of the title alone, so that a save needs no narrative. */
    private static DocumentTemplate template() {
        return Objects.requireNonNull(DocumentTemplate.parse("templates/plain.adoc.tpl", bytes("= {{title}}\n"))
                .value());
    }

    private static FormSchema schema() {
        return Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json", bytes(SCHEMA)).value());
    }

    private static DocumentDefinition definition() {
        return DocumentTransitionsTest.defined(
                new Kind("item", "register", COLLECTION, "schemas/item.schema.json", "templates/plain.adoc.tpl",
                        "workflows/approval.yaml", null),
                schema(), TestWorkflow.of(WORKFLOW),
                template());
    }

    /** A writer over the remote and the transitions of the kind whose references resolve through the catalogs. */
    private record Saving(DocumentTransitionsTest.Fixture fixture, DocumentTransitions transitions)
            implements AutoCloseable {

        /** Saves the item with the given fields beside its required ones, by the named transition. */
        DocumentTransitions.Result save(DocumentKey key, String transition, Map<String, Object> fields) {
            Map<String, @Nullable Object> data = new LinkedHashMap<>();
            data.put("title", "Tagged by " + transition);
            data.put("owner", "owner");
            data.putAll(fields);
            List<GitTreeEdit> edits = List.of(new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE,
                    new YamlDocumentCodec(schema()).encode(data)));
            return transitions.perform(TestPersons.caller("p-author"), ATTESTATION, key, transition,
                    DocumentTransitions.Change.of(edits, "Save"));
        }

        DocumentTransitions.Result submit(DocumentKey key, Map<String, Object> fields) {
            return save(key, "submit", fields);
        }

        @Override
        public void close() {
            fixture.close();
        }
    }

    private Saving open(LocalRemote remote, CatalogResolver catalogs) {
        DocumentTransitionsTest.seedMain(remote);
        var definition = definition();
        var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE));
        var links = DocumentTransitionsTest.links(temp, remote, definition.kind(), fixture.index(), catalogs);
        return new Saving(fixture, new DocumentTransitions(fixture.writer(), fixture.bareClone(), definition, links,
                TestPersons.DIRECTORY, DocumentTransitionsTest.VERIFY_EVERY));
    }

    private static DocumentTransitions.Result.Performed performed(DocumentTransitions.Result result) {
        return assertInstanceOf(DocumentTransitions.Result.Performed.class, result,
                () -> "performed: " + result.outcome() + " " + result.detail());
    }

    private static DocumentTransitions.Result.Refused refused(DocumentTransitions.Result result) {
        return assertInstanceOf(DocumentTransitions.Result.Refused.class, result,
                () -> "refused: " + result.outcome() + " " + result.detail());
    }

    private static ValidationResult invalid(String pointer, String message) {
        return new ValidationResult.Invalid(List.of(new Violation(pointer, message)));
    }

    /** Asserts a save refused as {@code INVALID} at one field, naming no value, with nothing saved. */
    private static void assertRefusedAt(String what, LocalRemote remote, DocumentKey key,
            DocumentTransitions.Result result, Expected expected) {
        String pointer = expected.pointer();
        String message = expected.message();
        String value = expected.value();
        var refusal = refused(result);
        assertAll(
                () -> assertEquals(FormsOutcome.INVALID, refusal.outcome(), what + ": a result, no exception"),
                () -> assertEquals(invalid(pointer, message), refusal.findings(), "the pointer of the field"),
                () -> assertFalse(String.valueOf(refusal.detail()).contains(value), "the detail names no value"),
                () -> assertFalse(String.valueOf(refusal.findings()).contains(value), "the finding names no value"),
                () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing saved"));
    }

    static Stream<Arguments> refusedTags() {
        return Stream.of(
                Arguments.of("a tag of a catalog that does not apply to documents",
                        Map.of("labels", List.of("catalogs/company/gip", "catalogs/skill/java")), "/labels/1",
                        CatalogReferences.NOT_FOR_DOCUMENTS, "catalogs/skill/java"),
                Arguments.of("an entry of a catalog that is no tag catalog",
                        Map.of("priority", "catalogs/team/payments"), "/priority", CatalogReferences.NOT_FOR_DOCUMENTS,
                        "catalogs/team/payments"),
                Arguments.of("a second tag of a catalog of the cardinality one, in one field",
                        Map.of("labels", List.of("catalogs/priority/high", "catalogs/priority/low")), "/labels/1",
                        CatalogReferences.SECOND_TAG, "catalogs/priority/low"),
                Arguments.of("a second tag of a catalog of the cardinality one, across two fields",
                        Map.of("labels", List.of("catalogs/priority/low"), "priority", "catalogs/priority/high"), "/priority",
                        CatalogReferences.SECOND_TAG, "catalogs/priority/high"),
                Arguments.of("an unknown tag", Map.of("labels", List.of("catalogs/company/nobody")), "/labels/0",
                        CatalogReferences.NO_SUCH_TAG, "catalogs/company/nobody"),
                Arguments.of("an unknown tag where the array carries the format",
                        Map.of("marks", List.of("catalogs/company/gip", "catalogs/company/nobody")), "/marks/1",
                        CatalogReferences.NO_SUCH_TAG, "catalogs/company/nobody"),
                Arguments.of("a text that is no reference", Map.of("priority", "urgent!"), "/priority",
                        CatalogReferences.NOT_A_TAG, "urgent!"));
    }

    @ParameterizedTest(name = "GDR-FORMS-10, GDR-FORMS-12: {0} is refused INVALID at its field, nothing saved")
    @MethodSource({"refusedTags", "refusedLinks"})
    void referenceRefused(String what, Map<String, Object> fields, String pointer, String message, String value,
            @Remote LocalRemote remote) {
        var key = document();
        try (var saving = open(remote, new TestCatalogs())) {

            var result = saving.submit(key, fields);

            assertRefusedAt(what, remote, key, result, new Expected(pointer, message, value));
        }
    }

    /** The field a save is refused at, the rule it breaks and the value no text may carry. */
    private record Expected(String pointer, String message, String value) {
    }

    @Test
    @DisplayName("GDR-FORMS-10: tags of catalogs that apply to documents are saved, one of a catalog of the cardinality one")
    void tagsAccepted(@Remote LocalRemote remote) {
        var key = document();
        try (var saving = open(remote, new TestCatalogs())) {

            var result = saving.submit(key, Map.of("labels", List.of("catalogs/company/gip", "catalogs/company/acme"), "marks",
                    List.of("catalogs/company/gip"), "priority", "catalogs/priority/high"));

            assertAll(
                    () -> performed(result),
                    () -> assertEquals("review", String.valueOf(DocumentTransitionsTest.state(remote.repository(),
                            StoreReferences.target(key), directory(key) + DocumentLayout.DOCUMENT_FILE)), "saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-10, GDR-FORMS-11: a document tagged by a save is found by one find over kind, state and tag")
    void taggedDocumentIsFound(@Remote LocalRemote remote) {
        var tagged = document();
        var other = document();
        var catalogs = new TestCatalogs();
        var definitions = List.of(definition());
        try (var saving = open(remote, catalogs);
             StoreIndex<DocumentEntry> index = DocumentTransitionsTest.value(StoreIndex.open(
                     saving.fixture().writer(), DocumentIndex.contributors(definitions)))) {
            var documents = new DocumentIndex(definitions, index, saving.fixture().bareClone(), catalogs);
            performed(saving.submit(tagged, Map.of("labels", List.of("catalogs/company/gip"), "priority", "catalogs/priority/high")));
            performed(saving.submit(other, Map.of("labels", List.of("catalogs/company/acme"))));

            var found = documents.find(DocumentQuery.kind("item").withState("review")
                    .withTags(TagCriteria.allOf("catalogs/company/gip")));

            var hits = DocumentTransitionsTest.value(found);
            assertAll(
                    () -> assertEquals(List.of(tagged), hits.stream().map(DocumentIndex.Hit::key).toList(),
                            "the document tagged catalogs/company/gip, indexed by its save"),
                    () -> assertEquals(List.of("catalogs/company/gip", "catalogs/priority/high"), hits.getFirst().entry().tags(),
                            "its entry holds the tags of every tag field"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-10: a retired tag the document holds stays, one newly assigned is refused at its field")
    void retiredTag(@Remote LocalRemote remote) {
        var holding = document();
        var assigning = document();
        var catalogs = new TestCatalogs();
        try (var saving = open(remote, catalogs)) {
            performed(saving.submit(holding, Map.of("labels", List.of("catalogs/company/former", "catalogs/company/gip"))));
            catalogs.retire("catalogs/company/former");

            var kept = saving.save(holding, "rework", Map.of("labels", List.of("catalogs/company/gip", "catalogs/company/former")));
            var added = refused(saving.save(holding, "submit", Map.of("labels", List.of("catalogs/company/former"), "marks",
                    List.of("catalogs/company/former"))));
            var assigned = saving.submit(assigning, Map.of("labels", List.of("catalogs/company/gip", "catalogs/company/former")));

            assertAll(
                    () -> performed(kept),
                    () -> assertEquals(invalid("/marks/0", CatalogReferences.RETIRED_TAG), added.findings(),
                            "the field that newly holds the retired tag, not the one that held it"),
                    () -> assertRefusedAt("a newly assigned retired tag", remote, assigning, assigned,
                            new Expected("/labels/1", CatalogReferences.RETIRED_TAG, "catalogs/company/former")));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-10: a tag catalog that cannot be read refuses the save as UNAVAILABLE, not as an invalid field")
    void unreadableTagCatalog(@Remote LocalRemote remote) {
        var key = document();
        var catalogs = new TestCatalogs();
        catalogs.fail(StoreOutcome.UNAVAILABLE);
        try (var saving = open(remote, catalogs)) {

            var result = saving.submit(key, Map.of("priority", "catalogs/priority/high"));

            assertAll(
                    () -> assertInstanceOf(DocumentTransitions.Result.NotPerformed.class, result,
                            "a result, no exception and no invalid field"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.UNAVAILABLE), result.outcome(),
                            "the outcome of the catalog passed on"),
                    () -> assertFalse(String.valueOf(result.detail()).contains("catalogs/priority/high"), "no value"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing saved"));
        }
    }

    static Stream<Arguments> refusedLinks() {
        return Stream.of(
                Arguments.of("an entry of a catalog the schema does not name", Map.of("team", "catalogs/role/reviewer"),
                        "/team", CatalogReferences.OTHER_CATALOG, "catalogs/role/reviewer"),
                Arguments.of("an entry of a third catalog, with two named", Map.of("contact", "catalogs/company/gip"),
                        "/contact", CatalogReferences.OTHER_CATALOG, "catalogs/company/gip"),
                Arguments.of("a link to a document", Map.of("team", "register/item/01JD8X0000000000000000000A"),
                        "/team", CatalogReferences.OTHER_CATALOG, "01JD8X0000000000000000000A"),
                Arguments.of("no entry of the named catalog", Map.of("team", "catalogs/team/nobody"), "/team",
                        CatalogReferences.NO_SUCH_TARGET, "catalogs/team/nobody"),
                Arguments.of("an item of another catalog, the format on the array",
                        Map.of("teams", List.of("catalogs/team/payments", "catalogs/role/reviewer")), "/teams/1",
                        CatalogReferences.OTHER_CATALOG, "catalogs/role/reviewer"),
                Arguments.of("an item of another catalog, the format on the items",
                        Map.of("contacts", List.of("catalogs/role/reviewer", "catalogs/company/gip")), "/contacts/1",
                        CatalogReferences.OTHER_CATALOG, "catalogs/company/gip"),
                Arguments.of("an item that is no link", Map.of("teams", List.of("someone else")), "/teams/0",
                        TypedLink.NEITHER_FORM, "someone else"),
                Arguments.of("an item that names no entry", Map.of("teams", List.of("catalogs/team/payments", "catalogs/team/nobody")),
                        "/teams/1", CatalogReferences.NO_SUCH_TARGET, "catalogs/team/nobody"));
    }

    @Test
    @DisplayName("GDR-FORMS-12: a link is accepted when its target is an entry of one of the named catalogs")
    void restrictedLinkAccepted(@Remote LocalRemote remote) {
        var first = document();
        var second = document();
        try (var saving = open(remote, new TestCatalogs())) {

            var ofTheOne = saving.submit(first, Map.of("team", "catalogs/team/payments", "contact", "catalogs/team/legacy", "related",
                    "catalogs/role/reviewer"));
            var ofTheOther = saving.submit(second, Map.of("contact", "catalogs/role/reviewer"));

            assertAll(
                    () -> performed(ofTheOne),
                    () -> performed(ofTheOther));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-12: a retired target the document holds stays valid, one newly assigned is refused")
    void retiredLinkTarget(@Remote LocalRemote remote) {
        var holding = document();
        var assigning = document();
        var unrestricted = document();
        var catalogs = new TestCatalogs();
        try (var saving = open(remote, catalogs)) {
            performed(saving.submit(holding, Map.of("team", "catalogs/team/legacy")));
            catalogs.retire("catalogs/team/legacy");

            var kept = saving.save(holding, "rework", Map.of("team", "catalogs/team/legacy"));
            var moved = refused(saving.save(holding, "submit", Map.of("contact", "catalogs/team/legacy")));
            var assigned = saving.submit(assigning, Map.of("team", "catalogs/team/legacy"));
            var free = saving.submit(unrestricted, Map.of("related", "catalogs/team/legacy"));

            assertAll(
                    () -> performed(kept),
                    () -> assertEquals(invalid("/contact", CatalogReferences.RETIRED_TARGET), moved.findings(),
                            "another field newly holds the retired entry"),
                    () -> assertRefusedAt("a newly assigned retired target", remote, assigning, assigned,
                            new Expected("/team", CatalogReferences.RETIRED_TARGET, "catalogs/team/legacy")),
                    () -> performed(free));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-12: a list of links keeps a retired target it holds, one newly entered is refused at its item")
    void retiredLinkInAList(@Remote LocalRemote remote) {
        var holding = document();
        var assigning = document();
        var catalogs = new TestCatalogs();
        try (var saving = open(remote, catalogs)) {
            performed(saving.submit(holding, Map.of("teams", List.of("catalogs/team/legacy"))));
            catalogs.retire("catalogs/team/legacy");

            var kept = saving.save(holding, "rework", Map.of("teams", List.of("catalogs/team/payments", "catalogs/team/legacy")));
            var assigned = saving.submit(assigning, Map.of("teams", List.of("catalogs/team/payments", "catalogs/team/legacy")));

            assertAll(
                    () -> performed(kept),
                    () -> assertRefusedAt("a newly entered retired item", remote, assigning, assigned,
                            new Expected("/teams/1", CatalogReferences.RETIRED_TARGET, "catalogs/team/legacy")));
        }
    }

    static Stream<Arguments> refusedKeywords() {
        return Stream.of(
                Arguments.of("an empty list", "\"format\": \"gdr-link\", \"gdr-catalogs\": []",
                        SchemaChecks.NO_CATALOG_NAMES),
                Arguments.of("a text", "\"format\": \"gdr-link\", \"gdr-catalogs\": \"team\"",
                        SchemaChecks.NO_CATALOG_NAMES),
                Arguments.of("a name twice", "\"format\": \"gdr-link\", \"gdr-catalogs\": [\"team\", \"team\"]",
                        SchemaChecks.NO_CATALOG_NAMES),
                Arguments.of("a name no catalog can carry", "\"format\": \"gdr-link\", \"gdr-catalogs\": [\"Team X\"]",
                        SchemaChecks.NO_CATALOG_NAMES),
                Arguments.of("an item that is no text", "\"format\": \"gdr-link\", \"gdr-catalogs\": [7]",
                        SchemaChecks.NO_CATALOG_NAMES),
                Arguments.of("a field without the link format", "\"gdr-catalogs\": [\"team\"]",
                        SchemaChecks.CATALOGS_WITHOUT_LINK),
                Arguments.of("a tag field", "\"format\": \"gdr-tag\", \"gdr-catalogs\": [\"team\"]",
                        SchemaChecks.CATALOGS_WITHOUT_LINK));
    }

    @ParameterizedTest(name = "GDR-FORMS-12: gdr-catalogs as {0} is MALFORMED when the schema is read")
    @MethodSource("refusedKeywords")
    void keywordRefused(String what, String keywords, String problem) {
        var schema = "{\"type\": \"object\", \"properties\": {\"team\": {\"type\": \"string\", " + keywords + "}}}";

        var result = FormSchema.parse("schemas/item.schema.json", bytes(schema));

        assertAll(
                () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), result.outcome(), what),
                () -> assertEquals("schemas/item.schema.json: " + problem, result.detail(),
                        "the path and the rule, nothing of the schema"));
    }
}
