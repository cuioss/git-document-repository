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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.bytes;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.state;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.mock;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.logging.LogRecord;
import java.util.stream.Collectors;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TypedLink;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The typed links of GDR-FORMS-8 at the requirement level, checked by a save through {@link DocumentTransitions} over a
 * {@code git-testing} local remote: a link to an existing document passes and one to a missing document is refused
 * {@code INVALID} at its field with nothing saved; a link to a thing inside a document passes when its document
 * exists and is refused when it does not, and a document link, a nested link and a catalog reference are stored and read
 * back as the text they were given; a retired catalog entry, which the catalog answers as retired, resolves and a
 * missing one is refused; a link field declared under {@code $ref} and under {@code allOf}, in a satisfied branch of
 * {@code anyOf} and {@code oneOf}, in {@code items}, under {@code $dynamicRef} and in a split part is checked like a plain
 * one, each refused by its own pointer when its target is missing; an exception a catalog resolver throws, on a
 * changed save, an unchanged one and a resumed finalize, propagates unchanged with nothing saved, while an
 * {@link UncheckedIOException} of the resolver on an unchanged save or a resumed finalize ends the transition as the
 * passed-on {@code FAILED} naming the class only; and no link text appears in a detail of a result or in a log record.
 * <p>
 * A resolver that throws one fixed exception is an EasyMock double expecting the one lookup of {@code catalogs/team/payments}
 * and verified; the catalogs over {@link #TEAMS} and the resolver that starts throwing during a test stay fixtures.
 * <p>
 * The schema, the catalog and the link forms are literals, being the contract; the ids of the documents are generated
 * ULIDs, unique enough to appear in no text by chance.
 */
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("Typed links checked on save (GDR-FORMS-8)")
class TypedLinkCheckTest {

    /**
     * The schema of the item with three link fields: {@code related} declared in place, {@code parent} through a
     * {@code $ref} and {@code reviewer} in a member of {@code allOf}.
     */
    private static final String SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "$defs": {"link": {"type": "string", "format": "gdr-link"}},
             "properties": {"title": {"type": "string"}, "owner": {"type": "string"}, "state": {"type": "string"},
                            "related": {"type": "string", "format": "gdr-link"},
                            "parent": {"$ref": "#/$defs/link"}},
             "allOf": [{"properties": {"reviewer": {"type": "string", "format": "gdr-link"}}}],
             "required": ["title", "owner"]}
            """;

    /**
     * The schema of the item with a link field at every location the validator reaches only through another keyword: a
     * branch of {@code anyOf} ({@code choice}) and of {@code oneOf} ({@code single}), the items of an array
     * ({@code links}), a {@code $dynamicRef} ({@code dynamic}) and the split part {@code details} ({@code source}).
     */
    private static final String LOCATIONS_SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "$defs": {"link": {"$dynamicAnchor": "link", "type": "string", "format": "gdr-link"}},
             "properties": {"title": {"type": "string"}, "owner": {"type": "string"}, "state": {"type": "string"},
                            "choice": {"anyOf": [{"type": "integer"}, {"type": "string", "format": "gdr-link"}]},
                            "single": {"oneOf": [{"type": "integer"}, {"type": "string", "format": "gdr-link"}]},
                            "links": {"type": "array", "items": {"type": "string", "format": "gdr-link"}},
                            "dynamic": {"$dynamicRef": "#link"},
                            "details": {"type": "object", "gdr-split": true,
                                        "properties": {"source": {"type": "string", "format": "gdr-link"}}}},
             "required": ["title", "owner"]}
            """;

    /** The pointers of the link fields of {@link #LOCATIONS_SCHEMA} that a save with a dangling link refuses. */
    private static final Set<String> LOCATION_POINTERS = Set.of("/choice", "/single", "/links/1", "/dynamic",
            "/details/source");

    /** The catalog of the tests: {@code team} holds {@code payments} and the retired {@code legacy}. */
    private static final Set<String> TEAMS = Set.of("payments", "legacy");

    /** Resolves an entry of {@link #TEAMS}, a retired one included, as the contract of the resolver requires. */
    private static final CatalogResolver CATALOGS = (catalog, id) -> StoreResult.ok("team".equals(catalog)
            && TEAMS.contains(id));

    /**
     * The catalog provider of the tests over {@link #TEAMS}: it answers from its entries, a retired one resolving as the
     * contract of {@link CatalogResolver} requires, and records every entry it was asked for, so a test sees that the
     * save consulted it.
     */
    private static final class TeamCatalog implements CatalogResolver {

        private final List<String> asked = new CopyOnWriteArrayList<>();

        @Override
        public StoreResult<Boolean> resolve(String catalog, String id) {
            asked.add(TypedLink.CATALOGS + "/" + catalog + "/" + id);
            return StoreResult.ok("team".equals(catalog) && TEAMS.contains(id));
        }
    }

    @TempDir
    Path temp;

    private static FormSchema schema() {
        return Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json", bytes(SCHEMA)).value());
    }

    /** A resolver that throws {@code failure} on its one expected lookup, {@code catalogs/team/payments}; verify it at the end. */
    private static CatalogResolver throwingOnPayments(RuntimeException failure) {
        CatalogResolver resolver = mock(CatalogResolver.class);
        expect(resolver.resolve("team", "payments")).andThrow(failure);
        replay(resolver);
        return resolver;
    }

    private static DocumentDefinition definition() {
        return DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(), schema(),
                TestWorkflow.defaults(), DocumentTransitionsTest.template());
    }

    /**
     * A writer over the remote, the link targets over its index and a catalog resolver, and the transitions of the kind
     * whose links resolve through them.
     */
    private record Linking(DocumentTransitionsTest.Fixture fixture, LinkTargets links, DocumentTransitions transitions)
            implements AutoCloseable {

        /** Saves a complete item with the given link fields by {@code submit}, the save that checks the links. */
        DocumentTransitions.Result submit(DocumentKey key, Map<String, String> links) {
            Map<String, @Nullable Object> data = new LinkedHashMap<>();
            data.put("title", "Linking");
            data.put("owner", "owner");
            data.putAll(links);
            List<GitTreeEdit> edits = List.of(
                    new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE,
                            new YamlDocumentCodec(schema()).encode(data)),
                    new GitTreeEdit.Put(directory(key) + "narrative/summary.adoc", bytes("A summary.\n")));
            return submit(key, edits);
        }

        /** Saves the given edits by {@code submit}. */
        DocumentTransitions.Result submit(DocumentKey key, List<GitTreeEdit> edits) {
            return transitions.perform(TestPersons.caller("p-author"), ATTESTATION, key, "submit",
                    DocumentTransitions.Change.of(edits, "Submit"));
        }

        @Override
        public void close() {
            fixture.close();
        }
    }

    private Linking open(LocalRemote remote) {
        return open(remote, definition(), CATALOGS);
    }

    private Linking open(LocalRemote remote, DocumentDefinition definition, CatalogResolver catalogs) {
        var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE));
        var links = DocumentTransitionsTest.links(temp, remote, definition.kind(), fixture.index(), catalogs);
        return new Linking(fixture, links, new DocumentTransitions(fixture.writer(), fixture.bareClone(), definition,
                links, TestPersons.DIRECTORY, DocumentTransitionsTest.VERIFY_EVERY));
    }

    private static FormSchema locationsSchema() {
        return Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json", bytes(LOCATIONS_SCHEMA)).value());
    }

    /**
     * The edits of a complete item of {@link #LOCATIONS_SCHEMA} with {@code link} at every link field, the second item
     * of {@code links} included, {@code present} as its first item, and {@code source} in the split part.
     */
    private static List<GitTreeEdit> atEveryLocation(DocumentKey key, String present, String link) {
        var codec = new YamlDocumentCodec(locationsSchema());
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("title", "Linking");
        data.put("owner", "owner");
        data.put("choice", link);
        data.put("single", link);
        data.put("links", List.of(present, link));
        data.put("dynamic", link);
        Map<String, @Nullable Object> details = new LinkedHashMap<>();
        details.put("source", link);
        return List.of(
                new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE, codec.encode(data)),
                new GitTreeEdit.Put(directory(key) + "parts/details.yaml", codec.part("details").encode(details)),
                new GitTreeEdit.Put(directory(key) + "narrative/summary.adoc", bytes("A summary.\n")));
    }

    private static DocumentTransitions.Result.Performed performed(DocumentTransitions.Result result) {
        return assertInstanceOf(DocumentTransitions.Result.Performed.class, result,
                () -> "performed: " + result.outcome() + " " + result.detail());
    }

    private static DocumentTransitions.Result.Refused refused(DocumentTransitions.Result result) {
        return assertInstanceOf(DocumentTransitions.Result.Refused.class, result,
                () -> "refused: " + result.outcome() + " " + result.detail());
    }

    /** Saves a document that later links target, so that it exists on its working branch and in the index. */
    private static DocumentKey existing(Linking linking) {
        var target = document();
        performed(linking.submit(target, Map.of()));
        return target;
    }

    private static String saved(LocalRemote remote, DocumentKey key) {
        return String.valueOf(state(remote.repository(), StoreReferences.target(key),
                directory(key) + DocumentLayout.DOCUMENT_FILE));
    }

    /** Every text a captured log record carries: message, parameters and the chain of its throwable. */
    private static List<String> logTexts() {
        List<String> texts = new ArrayList<>();
        for (LogRecord logRecord : TestLoggerFactory.getTestHandler().getRecords()) {
            texts.add(String.valueOf(logRecord.getMessage()));
            Object[] parameters = logRecord.getParameters();
            if (parameters != null) {
                for (Object parameter : parameters) {
                    texts.add(String.valueOf(parameter));
                }
            }
            for (Throwable thrown = logRecord.getThrown(); thrown != null; thrown = thrown.getCause()) {
                texts.add(String.valueOf(thrown));
            }
        }
        return texts;
    }

    @Test
    @DisplayName("GDR-FORMS-8: a link to an existing document passes, one to a missing document is refused INVALID")
    void documentLinks(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var linking = document();
        var dangling = document();
        var missing = Ulid.next();
        try (var fixture = open(remote)) {
            var target = existing(fixture);

            var passes = fixture.submit(linking, Map.of("related", "register/item/" + target.id()));
            var refusal = refused(fixture.submit(dangling, Map.of("related", "register/item/" + missing)));

            assertAll(
                    () -> performed(passes),
                    () -> assertEquals("review", saved(remote, linking), "the linking document is saved"),
                    () -> assertEquals(FormsOutcome.INVALID, refusal.outcome(), "invalid"),
                    () -> assertEquals(new ValidationResult.Invalid(List.of(new Violation("/related",
                            TransitionStep.NO_SUCH_TARGET))), refusal.findings(), "the pointer of the field"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(dangling)), "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-8: a field whose text has neither link form is refused INVALID, the message naming the rule")
    void textOfNeitherFormIsInvalid(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var neither = document();
        var badKind = document();
        try (var fixture = open(remote)) {
            var noLink = refused(fixture.submit(neither, Map.of("related", "payments")));
            var kind = refused(fixture.submit(badKind, Map.of("related", "register/Item/" + Ulid.next())));

            assertAll(
                    () -> assertEquals(FormsOutcome.INVALID, noLink.outcome(), "a text of one segment is invalid"),
                    () -> assertEquals(new ValidationResult.Invalid(List.of(new Violation("/related",
                            TypedLink.NEITHER_FORM))), noLink.findings(), "the pointer of the field and the rule"),
                    () -> assertEquals(FormsOutcome.INVALID, kind.outcome(), "a kind outside its form is invalid"),
                    () -> assertEquals(new ValidationResult.Invalid(List.of(new Violation("/related",
                            "link: kind: not of the form [a-z0-9-]+"))), kind.findings(), "the rule, never the text"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(neither)), "nothing saved"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(badKind)), "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-8: a link of the form with a colon is refused INVALID at its field, naming no value")
    void colonFormIsInvalid(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var document = document();
        var catalog = document();
        var id = Ulid.next();
        try (var fixture = open(remote)) {
            var documentLink = refused(fixture.submit(document, Map.of("parent", "register:item/" + id)));
            var catalogLink = refused(fixture.submit(catalog, Map.of("reviewer", "team:payments")));

            assertAll(
                    () -> assertEquals(new ValidationResult.Invalid(List.of(new Violation("/parent",
                            TypedLink.NEITHER_FORM))), documentLink.findings(), "the field path and the rule"),
                    () -> assertEquals(new ValidationResult.Invalid(List.of(new Violation("/reviewer",
                            TypedLink.NEITHER_FORM))), catalogLink.findings(), "the field path and the rule"),
                    () -> assertFalse(String.valueOf(documentLink.findings()).contains(id), "no value of the link"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(document)), "nothing saved"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(catalog)), "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-8: a document link, a nested link and a catalog reference are stored and read back in the "
            + "path form")
    void pathFormRoundTrip(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var linking = document();
        try (var fixture = open(remote)) {
            var target = existing(fixture);
            var document = new TypedLink.DocumentLink("register", "item", target.id());
            var nested = new TypedLink.DocumentLink("register", "item", target.id(),
                    List.of(new TypedLink.Part("practice", "sm"), new TypedLink.Part("finding", "F_1")));
            var entry = new TypedLink.CatalogLink("team", "payments");

            performed(fixture.submit(linking, Map.of("related", document.text(), "parent", nested.text(), "reviewer",
                    entry.text())));

            var stored = value(new YamlDocumentCodec(schema()).decode(bytes(Objects.requireNonNull(
                    files(remote.repository(), StoreReferences.target(linking))
                            .get(directory(linking) + DocumentLayout.DOCUMENT_FILE)))));
            assertAll("the stored links",
                    () -> assertEquals("register/item/" + target.id(), stored.get("related"), "the document link"),
                    () -> assertEquals("register/item/" + target.id() + "/practice/sm/finding/F_1",
                            stored.get("parent"), "the nested link"),
                    () -> assertEquals("catalogs/team/payments", stored.get("reviewer"), "the catalog reference"),
                    () -> assertEquals(StoreResult.ok(document), TypedLink.parse(String.valueOf(stored.get("related"))),
                            "read back as the document link"),
                    () -> assertEquals(StoreResult.ok(nested), TypedLink.parse(String.valueOf(stored.get("parent"))),
                            "read back as the nested link"),
                    () -> assertEquals(StoreResult.ok(entry), TypedLink.parse(String.valueOf(stored.get("reviewer"))),
                            "read back as the catalog reference"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-8: a link to a thing inside a document passes when its document exists and is refused when "
            + "it does not")
    void nestedLinks(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var linking = document();
        var dangling = document();
        var missing = Ulid.next();
        try (var fixture = open(remote)) {
            var target = existing(fixture);

            var passes = fixture.submit(linking, Map.of("related", "register/item/" + target.id()
                    + "/narrative/summary"));
            var refusal = refused(fixture.submit(dangling, Map.of("related", "register/item/" + missing
                    + "/narrative/summary")));

            assertAll(
                    () -> performed(passes),
                    () -> assertEquals(new ValidationResult.Invalid(List.of(new Violation("/related",
                            TransitionStep.NO_SUCH_TARGET))), refusal.findings(), "the document of the nested link"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(dangling)), "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-8: a retired catalog entry resolves, a catalog entry that does not exist is refused")
    void catalogLinks(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var retired = document();
        var active = document();
        var dangling = document();
        var catalog = new TeamCatalog();
        try (var fixture = open(remote, definition(), catalog)) {
            var toRetired = fixture.submit(retired, Map.of("related", "catalogs/team/legacy"));
            var askedForRetired = List.copyOf(catalog.asked);
            var resolved = fixture.links().exists(Objects.requireNonNull(TypedLink.parse("catalogs/team/legacy").value()));
            var toActive = fixture.submit(active, Map.of("related", "catalogs/team/payments"));
            var refusal = refused(fixture.submit(dangling, Map.of("related", "catalogs/team/unknown")));

            assertAll(
                    () -> assertEquals(FormsResult.ok(true), resolved, "the retired entry resolves as existing"),
                    () -> assertTrue(askedForRetired.contains("catalogs/team/legacy"),
                            "the save of the retired link asked the catalog"),
                    () -> assertTrue(catalog.asked.contains("catalogs/team/unknown"), "the refused link asked the catalog"),
                    () -> performed(toRetired),
                    () -> assertEquals("review", saved(remote, retired),
                            "the save linking the retired entry is performed"),
                    () -> performed(toActive),
                    () -> assertEquals(new ValidationResult.Invalid(List.of(new Violation("/related",
                            TransitionStep.NO_SUCH_TARGET))), refusal.findings(), "the missing entry"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(dangling)), "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-8: link fields under $ref and allOf are checked, existing targets pass, missing are refused")
    void linksUnderReferenceAndAllOf(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var linking = document();
        var dangling = document();
        try (var fixture = open(remote)) {
            var target = existing(fixture);

            var passes = fixture.submit(linking, Map.of("parent", "register/item/" + target.id(),
                    "reviewer", "catalogs/team/payments"));
            var refusal = refused(fixture.submit(dangling, Map.of("parent", "register/item/" + Ulid.next(),
                    "reviewer", "catalogs/team/unknown")));

            var invalid = assertInstanceOf(ValidationResult.Invalid.class, refusal.findings());
            assertAll(
                    () -> performed(passes),
                    () -> assertEquals(Set.of("/parent", "/reviewer"), invalid.violations().stream()
                            .map(Violation::pointer).collect(Collectors.toSet()), "both fields, by their pointers"),
                    () -> assertTrue(invalid.violations().stream().allMatch(violation -> TransitionStep.NO_SUCH_TARGET
                            .equals(violation.message())), "each a missing target"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(dangling)), "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-8: links under anyOf, oneOf, items, $dynamicRef and in a split part are refused when missing")
    void danglingLinksAtEveryLocation(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var dangling = document();
        var definition = DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(), locationsSchema(),
                TestWorkflow.defaults(), DocumentTransitionsTest.template());
        try (var fixture = open(remote, definition, CATALOGS)) {
            var target = existing(fixture);

            var refusal = refused(fixture.submit(dangling, atEveryLocation(dangling,
                    "register/item/" + target.id(), "register/item/" + Ulid.next())));

            var invalid = assertInstanceOf(ValidationResult.Invalid.class, refusal.findings());
            assertAll(
                    () -> assertEquals(FormsOutcome.INVALID, refusal.outcome(), "invalid"),
                    () -> assertEquals(LOCATION_POINTERS, invalid.violations().stream().map(Violation::pointer)
                            .collect(Collectors.toSet()), "every location by its pointer, the existing item not"),
                    () -> assertEquals(LOCATION_POINTERS.size(), invalid.violations().size(), "each field once"),
                    () -> assertTrue(invalid.violations().stream().allMatch(violation -> TransitionStep.NO_SUCH_TARGET
                            .equals(violation.message())), "each a missing target"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(dangling)), "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-8: links under anyOf, oneOf, items, $dynamicRef and in a split part pass when they resolve")
    void resolvingLinksAtEveryLocation(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var linking = document();
        var definition = DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(), locationsSchema(),
                TestWorkflow.defaults(), DocumentTransitionsTest.template());
        try (var fixture = open(remote, definition, CATALOGS)) {
            var target = existing(fixture);
            var link = "register/item/" + target.id();

            var passes = fixture.submit(linking, atEveryLocation(linking, "catalogs/team/legacy", link));

            assertAll(
                    () -> performed(passes),
                    () -> assertEquals("review", saved(remote, linking), "the linking document is saved"));
        }
    }

    /** The default states with a self-loop {@code keep} on {@code review}, whose save of the unchanged state runs no step. */
    private static final String SELF_LOOP_WORKFLOW = """
            start draft

            state draft
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> draft
                link next edit [noop] ()
                    mechanism intermediate-save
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
                link next keep [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review
                link next approve [noop] ()
                    mechanism finalize
                    do doc.perform
                        performed -> approved

            state approved terminal done success
            """;

    /**
     * Submits a document linking {@code catalogs/team/payments} with a resolver that answers from {@link #CATALOGS} until
     * {@code throwing} is set and then throws {@code failure}, then performs the self-loop {@code keep}, whose save of
     * the unchanged state runs no step, so {@code UnchangedSave} runs the link check itself: {@code check} is handed
     * the tip of the target branch after the submit and the call of {@code keep}, which it makes itself, inside the
     * open fixture.
     */
    private void keepWithResolverFailing(LocalRemote remote, DocumentKey key, RuntimeException failure,
            UnchangedKeep check) {
        AtomicBoolean throwing = new AtomicBoolean();
        CatalogResolver resolver = (catalog, id) -> {
            if (throwing.get()) {
                throw failure;
            }
            return CATALOGS.resolve(catalog, id);
        };
        var workflow = TestWorkflow.of(SELF_LOOP_WORKFLOW);
        var definition = DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(), schema(), workflow,
                DocumentTransitionsTest.template());
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                     new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
            var links = DocumentTransitionsTest.links(temp, remote, definition.kind(), fixture.index(), resolver);
            var transitions = new DocumentTransitions(fixture.writer(), fixture.bareClone(), definition, links,
                    TestPersons.DIRECTORY, DocumentTransitionsTest.VERIFY_EVERY);
            var linking = new Linking(fixture, links, transitions);
            performed(linking.submit(key, Map.of("related", "catalogs/team/payments")));
            var savedTip = tip(remote.repository(), StoreReferences.target(key));
            throwing.set(true);
            check.run(savedTip, () -> transitions.perform(TestPersons.caller("p-author"), ATTESTATION, key, "keep",
                    DocumentTransitions.Change.of(List.of(), "Keep")));
        }
    }

    /**
     * The checks of a test on a transition whose link check runs outside a step of the store, given the tip of the
     * target branch before it and the call of the transition.
     */
    @FunctionalInterface
    private interface UnchangedKeep {

        void run(@Nullable ObjectId savedTip, Supplier<DocumentTransitions.Result> transition);
    }

    @Test
    @DisplayName("GDR-FORMS-8: a catalog resolver throwing on an unchanged save propagates out of it, nothing written")
    void throwingResolverOnUnchangedSave(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var key = document();
        var secret = "resolver-" + Ulid.next();
        var failure = new IllegalStateException(secret);

        keepWithResolverFailing(remote, key, failure, (savedTip, keep) -> {
            var propagated = assertThrows(IllegalStateException.class, keep::get,
                    "the resolver's exception propagates out of the transition");

            assertAll(
                    () -> assertSame(failure, propagated, "the exception the resolver threw, not a wrapper"),
                    () -> assertTrue(logTexts().stream().noneMatch(text -> text.contains(secret)),
                            "no log record carries the message of the exception"),
                    () -> assertEquals(savedTip, tip(remote.repository(), StoreReferences.target(key)),
                            "the target branch stays at the submitted save"));
        });
    }

    @Test
    @DisplayName("GDR-FORMS-8: a catalog resolver failing on its I/O on an unchanged save ends it FAILED, class only")
    void uncheckedIoResolverOnUnchangedSave(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var key = document();
        var secret = "resolver-" + Ulid.next();

        keepWithResolverFailing(remote, key, new UncheckedIOException(new IOException(secret)), (savedTip, keep) -> {
            var result = keep.get();

            var notPerformed = assertInstanceOf(DocumentTransitions.Result.NotPerformed.class, result,
                    () -> "not performed: " + result.outcome() + " " + result.detail());
            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.FAILED)),
                            notPerformed.outcome(), "the passed-on FAILED, as the store gives a step failing on its I/O"),
                    () -> assertEquals(Optional.of(StoreReferences.target(key) + ": step: "
                                    + UncheckedIOException.class.getName()), result.detail(),
                            "the detail names the class of the exception only"),
                    () -> assertTrue(logTexts().stream().noneMatch(text -> text.contains(secret)),
                            "no log record carries the message of the exception"),
                    () -> assertEquals(savedTip, tip(remote.repository(), StoreReferences.target(key)),
                            "the target branch stays at the submitted save"));
        });
    }

    /**
     * Commits a document linking {@code catalogs/team/payments} straight onto the remote, in {@code review} and then
     * {@code approved} with no finalize, so performing {@code approve} again resumes its finalize; {@code check} is handed
     * the tip of the working branch and the call of {@code approve}, made with a resolver that throws {@code failure},
     * so {@code TransitionSave} runs the finalize-time link check on the tip itself.
     */
    private void resumedApproveWithResolverFailing(LocalRemote remote, DocumentKey key, RuntimeException failure,
            UnchangedKeep check) {
        var main = DocumentTransitionsTest.seedMain(remote);
        var codec = new YamlDocumentCodec(schema());
        var path = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var target = StoreReferences.target(key);
        var inReview = DocumentTransitionsTest.commit(remote.repository(), target,
                TestWorkflow.stored(path, codec.encode(linkingData()), "review"), main);
        var approved = DocumentTransitionsTest.savedThrough(remote.repository(), target, "approve",
                TestWorkflow.stored(path, codec.encode(linkingData()), "approved"), inReview);
        var resolver = throwingOnPayments(failure);
        var definition = definition();
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                     new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
            var links = DocumentTransitionsTest.links(temp, remote, definition.kind(), fixture.index(), resolver);
            var transitions = new DocumentTransitions(fixture.writer(), fixture.bareClone(), definition, links,
                    TestPersons.DIRECTORY, DocumentTransitionsTest.VERIFY_EVERY);
            check.run(approved, () -> transitions.perform(TestPersons.caller("p-author"), ATTESTATION, key, "approve",
                    DocumentTransitions.Change.of(List.of(), "Approve")));
        }
        verify(resolver);
    }

    /** The data of a complete item whose field {@code related} links the catalog entry {@code payments}. */
    private static Map<String, @Nullable Object> linkingData() {
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("title", "Linking");
        data.put("owner", "owner");
        data.put("related", "catalogs/team/payments");
        return data;
    }

    @Test
    @DisplayName("GDR-FORMS-8: a catalog resolver throwing on a resumed finalize propagates out of it, nothing finalized")
    void throwingResolverOnResumedFinalize(@Remote LocalRemote remote) {
        var key = document();
        var secret = "resolver-" + Ulid.next();
        var failure = new IllegalStateException(secret);

        resumedApproveWithResolverFailing(remote, key, failure, (approvedTip, approve) -> {
            var propagated = assertThrows(IllegalStateException.class, approve::get,
                    "the resolver's exception propagates out of the resumed finalize");

            assertAll(
                    () -> assertSame(failure, propagated, "the exception the resolver threw, not a wrapper"),
                    () -> assertTrue(logTexts().stream().noneMatch(text -> text.contains(secret)),
                            "no log record carries the message of the exception"),
                    () -> assertEquals(approvedTip, tip(remote.repository(), StoreReferences.target(key)),
                            "the working branch unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)),
                            "nothing finalized"));
        });
    }

    @Test
    @DisplayName("GDR-FORMS-8: a catalog resolver failing on its I/O on a resumed finalize ends it FAILED, class only")
    void uncheckedIoResolverOnResumedFinalize(@Remote LocalRemote remote) {
        var key = document();
        var secret = "resolver-" + Ulid.next();

        resumedApproveWithResolverFailing(remote, key, new UncheckedIOException(new IOException(secret)),
                (approvedTip, approve) -> {
                    var result = approve.get();

                    var notPerformed = assertInstanceOf(DocumentTransitions.Result.NotPerformed.class, result,
                            () -> "not performed: " + result.outcome() + " " + result.detail());
                    assertAll(
                            () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.FAILED)),
                                    notPerformed.outcome(), "the passed-on FAILED"),
                            () -> assertEquals(Optional.of(StoreReferences.target(key) + ": step: "
                                            + UncheckedIOException.class.getName()), result.detail(),
                                    "the detail names the class of the exception only"),
                            () -> assertTrue(logTexts().stream().noneMatch(text -> text.contains(secret)),
                                    "no log record carries the message of the exception"),
                            () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)),
                                    "nothing finalized"));
                });
    }

    @Test
    @DisplayName("GDR-FORMS-8: a catalog resolver throwing on a changed save propagates out of it with nothing saved")
    void throwingResolverOnChangedSave(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var key = document();
        var secret = "resolver-" + Ulid.next();
        var thrown = new IllegalStateException(secret);
        var resolver = throwingOnPayments(thrown);
        var definition = definition();
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                     new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
            var links = DocumentTransitionsTest.links(temp, remote, definition.kind(), fixture.index(), resolver);
            var linking = new Linking(fixture, links, new DocumentTransitions(fixture.writer(), fixture.bareClone(),
                    definition, links, TestPersons.DIRECTORY, DocumentTransitionsTest.VERIFY_EVERY));
            var link = Map.of("related", "catalogs/team/payments");

            var propagated = assertThrows(IllegalStateException.class, () -> linking.submit(key, link),
                    "the resolver's exception propagates out of the save");

            assertAll(
                    () -> assertSame(thrown, propagated, "the exception the resolver threw, not a wrapper"),
                    () -> assertTrue(logTexts().stream().noneMatch(text -> text.contains(secret)),
                            "no log record carries the message of the exception"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing saved"),
                    () -> verify(resolver));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-8: no link text appears in a detail of a result or in a log record")
    void linkTextsStayOutOfDetailsAndLogs(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var missing = Ulid.next();
        List<String> linkTexts = new ArrayList<>();
        List<String> details = new ArrayList<>();
        try (var fixture = open(remote)) {
            var target = existing(fixture);
            linkTexts.add("register/item/" + target.id());
            linkTexts.add("register/item/" + missing + "/narrative/summary");
            linkTexts.add("catalogs/team/unknown");
            linkTexts.add("register/other/" + Ulid.next());

            List<DocumentTransitions.Result> results = List.of(
                    fixture.submit(document(), Map.of("related", linkTexts.getFirst())),
                    fixture.submit(document(), Map.of("related", linkTexts.get(1))),
                    fixture.submit(document(), Map.of("reviewer", linkTexts.get(2))),
                    fixture.submit(document(), Map.of("parent", linkTexts.get(3))));
            results.forEach(result -> result.detail().ifPresent(details::add));

            List<String> texts = new ArrayList<>(logTexts());
            texts.addAll(details);
            // the id of the existing target is the key of a saved document, which the store may name; the missing id
            // is no key of any document, so it appears only as part of a link
            List<String> secrets = new ArrayList<>(linkTexts);
            secrets.add(missing);
            assertAll(
                    () -> performed(results.getFirst()),
                    () -> assertEquals(FormsOutcome.INVALID, results.get(1).outcome(), "a missing document"),
                    () -> assertEquals(FormsOutcome.INVALID, results.get(2).outcome(), "a missing catalog entry"),
                    () -> assertEquals(FormsOutcome.INVALID, results.get(3).outcome(), "a kind the configuration lacks"),
                    () -> assertFalse(details.isEmpty(), "the refusals carry details"),
                    () -> assertFalse(logTexts().isEmpty(), "log records were captured"),
                    () -> assertTrue(secrets.stream().noneMatch(secret -> texts.stream()
                                    .anyMatch(text -> text.contains(secret))),
                            "no detail and no log record carries a link text or the id of a link"));
        }
    }
}
