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
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The person fields of GDR-FORMS-13 at the requirement level, checked by a save through {@link DocumentTransitions}
 * over a {@code git-testing} local remote against an EasyMock {@link PersonDirectory} that answers each case: a newly
 * entered current member saves; a newly entered pseudonym without entry and a newly entered former member are refused
 * {@code INVALID} at the pointer of the field, with nothing saved and the value absent from the detail; a former member
 * the document already holds stays saveable without the directory being asked; a directory that is stale ends the save
 * with the passed-on {@code UNAVAILABLE}; and the save of a finalize checks a newly entered value as well, so nothing
 * is finalized. Each double expects the lookups of its case and is verified, so a lookup too many or too few fails.
 * <p>
 * The schema and the message are literals, being the contract; the pseudonyms are generated ULIDs, so no pseudonym
 * appears in a text by chance.
 */
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("Person fields checked on save (GDR-FORMS-13)")
class PersonFieldCheckTest {

    /** The schema of the item with the person field {@code reviewer}. */
    static final String SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"title": {"type": "string"}, "owner": {"type": "string"}, "state": {"type": "string"},
                            "reviewer": {"type": "string", "format": "gdr-person"}},
             "required": ["title", "owner"]}
            """;

    /** The caller of every transition. */
    private static final Caller AUTHOR = TestPersons.caller("p-author");

    @TempDir
    Path temp;

    private static String pseudonym() {
        return "p-" + Ulid.next();
    }

    private static StoreResult<PersonEntry> member(String pseudonym) {
        return StoreResult.ok(new PersonEntry.Member(pseudonym, "Name of " + pseudonym, Set.of(), List.of(), null,
                null));
    }

    private static StoreResult<PersonEntry> formerMember(String pseudonym) {
        return StoreResult.ok(new PersonEntry.FormerMember(pseudonym, Set.of()));
    }

    /** The answer of a directory for a pseudonym it holds no entry for. */
    private static StoreResult<PersonEntry> noEntry() {
        return StoreResult.passOn(GitResult.of(GitOutcome.NOT_FOUND, "no such entry"));
    }

    private static FormSchema schema() {
        return Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json", bytes(SCHEMA)).value());
    }

    /**
     * The fixture of {@link DocumentTransitionsTest} and transitions over it whose person fields the given directory
     * decides; the writer resolves the author through {@link TestPersons} as everywhere in the package.
     */
    private record Checking(DocumentTransitionsTest.Fixture fixture, DocumentTransitions transitions)
            implements AutoCloseable {

        DocumentTransitions.Result perform(Caller caller, Attestation attestation, DocumentKey key, String transition,
                List<GitTreeEdit> edits) {
            return transitions.perform(caller, attestation, key, transition, DocumentTransitions.Change.of(edits,
                    "Transition " + transition));
        }

        @Override
        public void close() {
            fixture.close();
        }
    }

    private Checking open(LocalRemote remote, PersonDirectory persons) {
        return open(remote, persons, schema());
    }

    private Checking open(LocalRemote remote, PersonDirectory persons, FormSchema schema) {
        DocumentTransitionsTest.seedMain(remote);
        var definition = DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(), schema,
                Workflow.defaultWorkflow(), DocumentTransitionsTest.template());
        var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE));
        var links = DocumentTransitionsTest.links(temp, remote, definition.kind(), fixture.index());
        return new Checking(fixture, new DocumentTransitions(fixture.writer(), fixture.bareClone(), definition, links,
                persons, DocumentTransitionsTest.VERIFY_EVERY));
    }

    /** The edits of a complete item, with {@code reviewer} when it is not {@code null}. */
    private static List<GitTreeEdit> item(DocumentKey key, @Nullable String reviewer) {
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("title", "Reviewed");
        data.put("owner", "owner");
        if (reviewer != null) {
            data.put("reviewer", reviewer);
        }
        return edits(key, schema(), data);
    }

    /** The edits that write {@code data}, encoded after {@code schema}, and the narrative. */
    private static List<GitTreeEdit> edits(DocumentKey key, FormSchema schema, Map<String, @Nullable Object> data) {
        return List.of(
                new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE,
                        new YamlDocumentCodec(schema).encode(data)),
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

    private static @Nullable Object saved(LocalRemote remote, DocumentKey key) {
        return state(remote.repository(), StoreReferences.target(key), directory(key) + DocumentLayout.DOCUMENT_FILE);
    }

    private static final ValidationResult.Invalid NOT_A_MEMBER = new ValidationResult.Invalid(List.of(
            new Violation("/reviewer", TransitionStep.NOT_A_CURRENT_MEMBER)));

    @Test
    @DisplayName("GDR-FORMS-13: a newly entered current member saves")
    void currentMember(@Remote LocalRemote remote) {
        var key = document();
        var reviewer = pseudonym();
        PersonDirectory persons = mock(PersonDirectory.class);
        expect(persons.entry(reviewer)).andReturn(member(reviewer));
        replay(persons);
        try (var fixture = open(remote, persons)) {

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "submit", item(key, reviewer));

            assertAll(
                    () -> performed(result),
                    () -> assertEquals("review", saved(remote, key), "the document is saved"),
                    () -> verify(persons));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-13: a newly entered pseudonym without entry is INVALID at the field, the value not named")
    void unknownPseudonym(@Remote LocalRemote remote) {
        var key = document();
        var reviewer = pseudonym();
        PersonDirectory persons = mock(PersonDirectory.class);
        expect(persons.entry(reviewer)).andReturn(noEntry());
        replay(persons);
        try (var fixture = open(remote, persons)) {

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "submit", item(key, reviewer));

            var refusal = refused(result);
            assertAll(
                    () -> assertEquals(FormsOutcome.INVALID, refusal.outcome(), "invalid"),
                    () -> assertEquals(NOT_A_MEMBER, refusal.findings(), "the pointer of the field"),
                    () -> assertFalse(refusal.detail().orElseThrow().contains(reviewer), "the value is not named"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing saved"),
                    () -> verify(persons));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-13: a newly entered former member is INVALID at the field")
    void newFormerMember(@Remote LocalRemote remote) {
        var key = document();
        var reviewer = pseudonym();
        PersonDirectory persons = mock(PersonDirectory.class);
        expect(persons.entry(reviewer)).andReturn(formerMember(reviewer));
        replay(persons);
        try (var fixture = open(remote, persons)) {

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "submit", item(key, reviewer));

            var refusal = refused(result);
            assertAll(
                    () -> assertEquals(NOT_A_MEMBER, refusal.findings(), "the pointer of the field"),
                    () -> assertFalse(refusal.detail().orElseThrow().contains(reviewer), "the value is not named"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing saved"),
                    () -> verify(persons));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-13: a value the directory answers MALFORMED for is INVALID at the field")
    void malformedPseudonym(@Remote LocalRemote remote) {
        var key = document();
        var reviewer = pseudonym();
        PersonDirectory persons = mock(PersonDirectory.class);
        expect(persons.entry(reviewer)).andReturn(StoreResult.of(StoreOutcome.MALFORMED, "not a pseudonym"));
        replay(persons);
        try (var fixture = open(remote, persons)) {

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "submit", item(key, reviewer));

            var refusal = refused(result);
            assertAll(
                    () -> assertEquals(NOT_A_MEMBER, refusal.findings(), "the pointer of the field"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing saved"),
                    () -> verify(persons));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-13: a former member the document already holds stays saveable, the directory not asked")
    void heldFormerMember(@Remote LocalRemote remote) {
        var key = document();
        var reviewer = pseudonym();
        PersonDirectory persons = mock(PersonDirectory.class);
        // a current member when entered and asked once only: the held value of the rework passes unchecked, so the
        // directory answering a former member by then cannot refuse it, and a second lookup fails the test
        expect(persons.entry(reviewer)).andReturn(member(reviewer));
        replay(persons);
        try (var fixture = open(remote, persons)) {
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", item(key, reviewer)));

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "rework", item(key, reviewer));

            assertAll(
                    () -> performed(result),
                    () -> assertEquals("draft", saved(remote, key), "saved with the held value"),
                    () -> verify(persons));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-13: with the format on a list, an item that is no current member is INVALID at the item")
    void listOfPersons(@Remote LocalRemote remote) {
        var key = document();
        var current = pseudonym();
        var former = pseudonym();
        PersonDirectory persons = mock(PersonDirectory.class);
        expect(persons.entry(current)).andReturn(member(current));
        expect(persons.entry(former)).andReturn(formerMember(former));
        replay(persons);
        var schema = Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json", bytes(SCHEMA.replace(
                "\"reviewer\": {\"type\": \"string\"", "\"reviewer\": {\"type\": \"array\""))).value());
        Map<String, @Nullable Object> data = new LinkedHashMap<>(Map.of("title", "Reviewed", "owner", "owner",
                "reviewer", List.of(current, former)));
        try (var fixture = open(remote, persons, schema)) {

            var refusal = refused(fixture.perform(AUTHOR, ATTESTATION, key, "submit", edits(key, schema, data)));

            assertAll(
                    () -> assertEquals(new ValidationResult.Invalid(List.of(new Violation("/reviewer/1",
                            TransitionStep.NOT_A_CURRENT_MEMBER))), refusal.findings(), "the pointer of the item"),
                    () -> assertFalse(refusal.detail().orElseThrow().contains(former), "the value is not named"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing saved"),
                    () -> verify(persons));
        }
    }

    /** The schema of an item with a list of reviewers and a list of steps that each name an owner. */
    private static final String LIST_SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"title": {"type": "string"}, "owner": {"type": "string"}, "state": {"type": "string"},
                            "reviewers": {"type": "array", "items": {"type": "string", "format": "gdr-person"}},
                            "steps": {"type": "array", "items": {"type": "object",
                                      "properties": {"0": {"type": "string", "format": "gdr-person"}}}}},
             "required": ["title", "owner"]}
            """;

    private static LinkFields.Field person(String pointer, String pseudonym) {
        return new LinkFields.Field(pointer, pseudonym);
    }

    private static Map<String, Object> reviewers(String... pseudonyms) {
        return Map.of("reviewers", List.of(pseudonyms));
    }

    /** The person fields of {@code data}, valid for {@link #LIST_SCHEMA}, that the tip does not hold. */
    private static List<LinkFields.Field> entered(Map<String, Object> data, Map<String, Object> tip) {
        var schema = Objects.requireNonNull(FormSchema.parse("schemas/list.schema.json", bytes(LIST_SCHEMA)).value());
        return LinkFields.entered(persons(schema, data), data, persons(schema, tip), tip);
    }

    private static List<LinkFields.Field> persons(FormSchema schema, Map<String, Object> data) {
        var formats = new SchemaValidator().evaluate(schema, data).formats();
        return LinkFields.collect(data, formats, LinkFields.PERSON_FORMAT);
    }

    /** A schema whose field {@code value} is a person only when {@code kind} says so. */
    private static final String CONDITIONAL_SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"title": {"type": "string"}, "owner": {"type": "string"}, "state": {"type": "string"},
                            "kind": {"type": "string"}, "value": {"type": "string"}},
             "if": {"properties": {"kind": {"const": "person"}}},
             "then": {"properties": {"value": {"format": "gdr-person"}}}}
            """;

    private static List<GitTreeEdit> conditional(DocumentKey key, FormSchema schema, String kind, String value) {
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("title", "Reviewed");
        data.put("owner", "owner");
        data.put("kind", kind);
        data.put("value", value);
        return List.of(
                new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE,
                        new YamlDocumentCodec(schema).encode(data)),
                new GitTreeEdit.Put(directory(key) + "narrative/summary.adoc", bytes("A summary.\n")));
    }

    @Test
    @DisplayName("GDR-FORMS-13: a value the tip holds in a field that was no person field is newly entered")
    void valueOfAnotherKindIsNotHeld(@Remote LocalRemote remote) {
        var key = document();
        var unknown = pseudonym();
        PersonDirectory persons = mock(PersonDirectory.class);
        expect(persons.entry(unknown)).andReturn(noEntry());
        replay(persons);
        var schema = Objects.requireNonNull(
                FormSchema.parse("schemas/item.schema.json", bytes(CONDITIONAL_SCHEMA)).value());
        try (var fixture = open(remote, persons, schema)) {
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", conditional(key, schema, "text", unknown)));

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "rework",
                    conditional(key, schema, "person", unknown));

            var refusal = refused(result);
            assertAll(
                    () -> assertEquals(new ValidationResult.Invalid(List.of(
                                    new Violation("/value", TransitionStep.NOT_A_CURRENT_MEMBER))), refusal.findings(),
                            "the field that became a person field"),
                    () -> assertEquals("review", saved(remote, key), "the saved document is unchanged"),
                    () -> verify(persons));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-13: a former member held by a tip the schema no longer accepts stays saveable")
    void heldByTipNoLongerValid(@Remote LocalRemote remote) {
        var key = document();
        var leaving = pseudonym();
        PersonDirectory persons = mock(PersonDirectory.class);
        replay(persons);
        try (var fixture = open(remote, persons)) {
            // saved under an earlier schema: the title is no string
            DocumentTransitionsTest.commit(remote.repository(), StoreReferences.target(key),
                    Map.of(directory(key) + DocumentLayout.DOCUMENT_FILE,
                            bytes("title: 7\nowner: owner\nreviewer: " + leaving + "\ngdr: {state: draft}\n")),
                    tip(remote.repository(), StoreReferences.MAIN));
            value(fixture.fixture().writer().fetch());

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "submit", item(key, leaving));

            assertAll(
                    () -> performed(result),
                    () -> assertEquals("review", saved(remote, key), "saved with the held value"),
                    () -> verify(persons));
        }
    }

    /** A schema with a person field and a split part. */
    private static final String SPLIT_SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"title": {"type": "string"}, "owner": {"type": "string"}, "state": {"type": "string"},
                            "reviewer": {"type": "string", "format": "gdr-person"},
                            "details": {"type": "object", "gdr-split": true,
                                        "properties": {"note": {"type": "string"}}}},
             "required": ["title", "owner"]}
            """;

    @Test
    @DisplayName("GDR-FORMS-13: a tip whose data cannot be read refuses the save, the directory not asked")
    void unreadableTipData(@Remote LocalRemote remote) {
        var key = document();
        PersonDirectory persons = mock(PersonDirectory.class);
        replay(persons);
        var schema = Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json", bytes(SPLIT_SCHEMA)).value());
        var details = directory(key) + "parts/details.yaml";
        try (var fixture = open(remote, persons, schema)) {
            var seeded = DocumentTransitionsTest.commit(remote.repository(), StoreReferences.target(key),
                    Map.of(directory(key) + DocumentLayout.DOCUMENT_FILE,
                            bytes("title: Reviewed\nowner: owner\ngdr: {state: draft}\n"),
                            details, bytes("note: [unterminated\n")),
                    tip(remote.repository(), StoreReferences.MAIN));
            value(fixture.fixture().writer().fetch());
            List<GitTreeEdit> edits = new ArrayList<>(item(key, pseudonym()));
            edits.add(new GitTreeEdit.Put(details, bytes("note: readable\n")));

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "submit", edits);
            var afterRefusal = tip(remote.repository(), StoreReferences.target(key));
            // the control: without a person field the tip data are not read, so the same save goes through
            List<GitTreeEdit> withoutPerson = new ArrayList<>(item(key, null));
            withoutPerson.add(new GitTreeEdit.Put(details, bytes("note: readable\n")));
            var control = fixture.perform(AUTHOR, ATTESTATION, key, "submit", withoutPerson);

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), result.outcome(),
                            "the outcome of the unreadable tip passed on"),
                    () -> assertEquals(seeded, afterRefusal, "nothing saved"),
                    () -> performed(control),
                    () -> verify(persons));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-13: transitions without a person directory are refused at construction")
    void withoutDirectory(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var definition = DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(), schema(),
                Workflow.defaultWorkflow(), DocumentTransitionsTest.template());
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                     new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
            var writer = fixture.writer();
            var clone = fixture.bareClone();
            var links = DocumentTransitionsTest.links(temp, remote, definition.kind(), fixture.index());
            PersonDirectory none = nullValue();

            assertThrows(NullPointerException.class, () -> new DocumentTransitions(writer, clone, definition, links,
                    none, DocumentTransitionsTest.VERIFY_EVERY));
        }
    }

    /** Returns {@code null} where the signature forbids it. */
    private static <T> @Nullable T nullValue() {
        return null;
    }

    @Test
    @DisplayName("GDR-FORMS-13: every string of a tip is found with its pointer")
    void stringsOfData() {
        var first = pseudonym();
        var second = pseudonym();

        assertEquals(List.of(person("/a~1b~0c/0", first), person("/a~1b~0c/1/owner", second)),
                LinkFields.strings(Map.of("a/b~c", List.of(first, Map.of("owner", second)))));
    }

    @Test
    @DisplayName("GDR-FORMS-13: a held person in a list may shift and move")
    void heldPersonMovesInList() {
        var first = pseudonym();
        var second = pseudonym();
        var tip = reviewers(first, second);

        assertAll(
                () -> assertEquals(List.of(), entered(reviewers(second), tip), "an entry before it removed"),
                () -> assertEquals(List.of(), entered(reviewers(second, first), tip), "reordered"));
    }

    @Test
    @DisplayName("GDR-FORMS-13: a person in a list more often than before is new at the added entry")
    void heldPersonAddedAgain() {
        var held = pseudonym();
        var other = pseudonym();

        assertAll(
                () -> assertEquals(List.of(person("/reviewers/1", held)),
                        entered(reviewers(held, held), reviewers(held)), "appended"),
                () -> assertEquals(List.of(person("/reviewers/0", held)),
                        entered(reviewers(held, held), reviewers(other, held)), "put before the held entry"));
    }

    @Test
    @DisplayName("GDR-FORMS-13: one field of all items of a list, a member named 0 being a member")
    void heldPersonMovesBetweenItems() {
        var held = pseudonym();
        Map<String, Object> tip = Map.of("steps", List.of(Map.of(), Map.of("0", held)));

        assertAll(
                () -> assertEquals(List.of(), entered(Map.of("steps", List.of(Map.of("0", held))), tip), "shifted"),
                () -> assertEquals(List.of(person("/steps/0/0", held)),
                        entered(Map.of("steps", List.of(Map.of("0", held)), "reviewers", List.of()), Map.of()),
                        "no tip"),
                () -> assertEquals(List.of(person("/reviewers/0", held)), entered(reviewers(held), tip),
                        "held in another field"));
    }

    @Test
    @DisplayName("GDR-FORMS-13: a save that removes an entry before a former member in a list is performed")
    void formerMemberShiftsInList(@Remote LocalRemote remote) {
        var key = document();
        var leaving = pseudonym();
        var staying = pseudonym();
        PersonDirectory persons = mock(PersonDirectory.class);
        // each asked once, when entered: the rework must pass without a further lookup
        expect(persons.entry(leaving)).andReturn(member(leaving));
        expect(persons.entry(staying)).andReturn(member(staying));
        replay(persons);
        var schema = Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json", bytes(LIST_SCHEMA)).value());
        try (var fixture = open(remote, persons, schema)) {
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit",
                    listItem(key, schema, List.of(leaving, staying))));

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "rework", listItem(key, schema, List.of(staying)));

            assertAll(
                    () -> performed(result),
                    () -> assertEquals("draft", saved(remote, key), "saved with the shifted value"),
                    () -> verify(persons));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-13: a former member added to a further entry of a list is INVALID at the added entry")
    void formerMemberAddedToList(@Remote LocalRemote remote) {
        var key = document();
        var leaving = pseudonym();
        PersonDirectory persons = mock(PersonDirectory.class);
        expect(persons.entry(leaving)).andReturn(member(leaving)).andReturn(formerMember(leaving));
        replay(persons);
        var schema = Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json", bytes(LIST_SCHEMA)).value());
        try (var fixture = open(remote, persons, schema)) {
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit",
                    listItem(key, schema, List.of(leaving))));

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "rework",
                    listItem(key, schema, List.of(leaving, leaving)));

            var refusal = refused(result);
            assertAll(
                    () -> assertEquals(new ValidationResult.Invalid(List.of(
                                    new Violation("/reviewers/1", TransitionStep.NOT_A_CURRENT_MEMBER))), refusal.findings(),
                            "the pointer of the added entry"),
                    () -> assertEquals("review", saved(remote, key), "the saved document is unchanged"),
                    () -> verify(persons));
        }
    }

    private static List<GitTreeEdit> listItem(DocumentKey key, FormSchema schema, List<String> reviewers) {
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("title", "Reviewed");
        data.put("owner", "owner");
        data.put("reviewers", reviewers);
        return edits(key, schema, data);
    }

    @Test
    @DisplayName("GDR-FORMS-13: a stale directory ends the save with the passed-on UNAVAILABLE")
    void staleDirectory(@Remote LocalRemote remote) {
        var key = document();
        var reviewer = pseudonym();
        PersonDirectory persons = mock(PersonDirectory.class);
        expect(persons.entry(reviewer)).andReturn(StoreResult.of(StoreOutcome.UNAVAILABLE, "the directory is stale"));
        replay(persons);
        try (var fixture = open(remote, persons)) {

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "submit", item(key, reviewer));

            var notPerformed = assertInstanceOf(DocumentTransitions.Result.NotPerformed.class, result,
                    () -> "not performed: " + result.outcome() + " " + result.detail());
            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.UNAVAILABLE), notPerformed.outcome(),
                            "the outcome of the directory passed on"),
                    () -> assertFalse(notPerformed.detail().orElseThrow().contains(reviewer), "the value is not named"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing saved"),
                    () -> verify(persons));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-13: the save of a finalize checks a newly entered value, so nothing is finalized")
    void finalizeChecks(@Remote LocalRemote remote) {
        var key = document();
        var unknown = pseudonym();
        var member = pseudonym();
        PersonDirectory persons = mock(PersonDirectory.class);
        expect(persons.entry(unknown)).andReturn(noEntry());
        expect(persons.entry(member)).andReturn(member(member));
        replay(persons);
        try (var fixture = open(remote, persons)) {
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", item(key, null)));
            var mainBefore = tip(remote.repository(), StoreReferences.MAIN);

            var refusedApproval = fixture.perform(AUTHOR, ATTESTATION, key, "approve", item(key, unknown));
            var mainAfterRefusal = tip(remote.repository(), StoreReferences.MAIN);
            var approved = fixture.perform(AUTHOR, ATTESTATION, key, "approve", item(key, member));

            assertAll(
                    () -> assertEquals(NOT_A_MEMBER, refused(refusedApproval).findings(), "the pointer of the field"),
                    () -> assertEquals(mainBefore, mainAfterRefusal, "nothing finalized"),
                    () -> performed(approved),
                    () -> assertEquals("approved", saved(remote, key), "a current member finalizes"),
                    () -> verify(persons));
        }
    }
}

