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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.state;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.mock;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.eclipse.jgit.lib.ObjectId;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * A save onto a stored document whose check is beyond a bound of {@link MatchBudget} (GDR-FORMS-2), against a
 * {@code git-testing} local remote: such a document was stored under another schema, since no save makes one. The
 * data of the save are checked, so one edit that brings the document within the bound is saved; and what the stored
 * document held stays, a former member (GDR-FORMS-13), a retired tag (GDR-FORMS-10) and a retired link target
 * (GDR-FORMS-12), while a newly entered one is refused at its field.
 * <p>
 * Each case runs beyond both bounds: the evaluations of the schema, by a tree of 20 levels under two branches, and
 * the matches of a pattern, by a text longer than a match takes. The schema, the sizes and the messages are the
 * contract and kept as literals; the pseudonyms are generated ULIDs.
 */
@DisplayName("A save onto a stored document beyond a bound (GDR-FORMS-2)")
class StoredBeyondTheBoundTest {

    /**
     * The schema of the item: two person fields, two tag fields, two link fields restricted to a catalog, a text with
     * a pattern and a tree whose two branches describe the same children.
     */
    private static final String SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"title": {"type": "string"}, "owner": {"type": "string"},
                            "reviewer": {"type": "string", "format": "gdr-person"},
                            "deputy": {"type": "string", "format": "gdr-person"},
                            "labels": {"type": "array", "items": {"type": "string", "format": "gdr-tag"}},
                            "marks": {"type": "array", "items": {"type": "string", "format": "gdr-tag"}},
                            "team": {"type": "string", "format": "gdr-link", "gdr-catalogs": ["team"]},
                            "contact": {"type": "string", "format": "gdr-link", "gdr-catalogs": ["team"]},
                            "code": {"type": "string", "pattern": "^[a-z]*$"},
                            "tree": {"$ref": "#/$defs/node"}},
             "required": ["title", "owner"],
             "$defs": {"node": {"type": "object",
               "allOf": [{"properties": {"children": {"type": "array", "items": {"$ref": "#/$defs/node"}}}},
                         {"properties": {"children": {"items": {"$ref": "#/$defs/node"}}}}]}}}
            """;

    /** A workflow whose two saves alternate. */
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

    private static final String RETIRED_TAG = "catalogs/company/former";
    private static final String RETIRED_TEAM = "catalogs/team/legacy";

    /** What takes the check of the stored document beyond a bound, as a line of its YAML. */
    enum Beyond {

        /** A tree of 20 levels: each level doubles the evaluations, a million of them made again. */
        EVALUATIONS("tree: " + "{children: [".repeat(20) + "{}" + "]}".repeat(20)),

        /** A text of 4,097 characters, one more than a match against a pattern takes. */
        PATTERN_MATCHES("code: " + "a".repeat(4_097));

        private final String line;

        Beyond(String line) {
            this.line = line;
        }
    }

    @TempDir
    Path temp;

    private static FormSchema schema() {
        return Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json", bytes(SCHEMA)).value());
    }

    /** A writer over the remote and transitions whose person fields the given directory decides. */
    private record Saving(DocumentTransitionsTest.Fixture fixture, DocumentTransitions transitions)
            implements AutoCloseable {

        /** Saves the item with the given fields beside its required ones; neither the tree nor the code is among them. */
        DocumentTransitions.Result submit(DocumentKey key, Map<String, Object> fields) {
            Map<String, @Nullable Object> data = new LinkedHashMap<>();
            data.put("title", "Stored");
            data.put("owner", "owner");
            data.putAll(fields);
            List<GitTreeEdit> edits = List.of(new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE,
                    new YamlDocumentCodec(schema()).encode(data)));
            return transitions.perform(TestPersons.caller("p-author"), ATTESTATION, key, "submit",
                    DocumentTransitions.Change.of(edits, "Save"));
        }

        @Override
        public void close() {
            fixture.close();
        }
    }

    private Saving open(LocalRemote remote, PersonDirectory persons, CatalogResolver catalogs) {
        DocumentTransitionsTest.seedMain(remote);
        var definition = DocumentTransitionsTest.defined(
                new Kind("item", "register", COLLECTION, "schemas/item.schema.json", "templates/plain.adoc.tpl",
                        "workflows/approval.cwf", null),
                schema(), TestWorkflow.of(WORKFLOW),
                Objects.requireNonNull(DocumentTemplate.parse("templates/plain.adoc.tpl", bytes("= {{title}}\n"))
                        .value()));
        var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE));
        var links = DocumentTransitionsTest.links(temp, remote, definition.kind(), fixture.index(), catalogs);
        return new Saving(fixture, new DocumentTransitions(fixture.writer(), fixture.bareClone(), definition, links,
                persons, DocumentTransitionsTest.VERIFY_EVERY));
    }

    /**
     * Stores a document beyond a bound, as a commit of another origin than a save: it holds a person, a tag and a link
     * target, each in the first field of its format.
     */
    private static ObjectId stored(LocalRemote remote, Saving saving, DocumentKey key, Beyond beyond, String reviewer) {
        ObjectId commit = DocumentTransitionsTest.commit(remote.repository(), StoreReferences.target(key),
                TestWorkflow.stored(directory(key) + DocumentLayout.DOCUMENT_FILE,
                        bytes("title: Stored\nowner: owner\nreviewer: " + reviewer + "\nlabels: [" + RETIRED_TAG
                                + "]\nteam: " + RETIRED_TEAM + "\n" + beyond.line + "\n"), "draft"),
                tip(remote.repository(), StoreReferences.MAIN));
        value(saving.fixture().writer().fetch());
        return commit;
    }

    /** The fields the stored document holds a value in, with those values. */
    private static Map<String, Object> held(String reviewer) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("reviewer", reviewer);
        fields.put("labels", List.of(RETIRED_TAG));
        fields.put("team", RETIRED_TEAM);
        return fields;
    }

    private static TestCatalogs retiredCatalogs() {
        var catalogs = new TestCatalogs();
        catalogs.retire(RETIRED_TAG);
        catalogs.retire(RETIRED_TEAM);
        return catalogs;
    }

    private static ValidationResult refusedAt(DocumentTransitions.Result result) {
        return assertInstanceOf(DocumentTransitions.Result.Refused.class, result,
                () -> "refused: " + result.outcome() + " " + result.detail()).findings();
    }

    private static ValidationResult invalid(String pointer, String message) {
        return new ValidationResult.Invalid(List.of(new Violation(pointer, message)));
    }

    @ParameterizedTest(name = "GDR-FORMS-2: beyond the bound of {0}, one edit brings the stored document within it and"
            + " is saved, and the former member, the retired tag and the retired target it held stay")
    @EnumSource(Beyond.class)
    void editWithinTheBoundIsSavedWithWhatWasHeld(Beyond beyond, @Remote LocalRemote remote) {
        var key = document();
        var leaving = "p-" + Ulid.next();
        // no lookup is expected: a held person is not asked for, and a lookup fails the test
        PersonDirectory persons = mock(PersonDirectory.class);
        replay(persons);
        try (var saving = open(remote, persons, retiredCatalogs())) {
            var before = stored(remote, saving, key, beyond, leaving);

            var result = saving.submit(key, held(leaving));

            assertAll(
                    () -> assertInstanceOf(DocumentTransitions.Result.Performed.class, result,
                            () -> "performed: " + result.outcome() + " " + result.detail()),
                    () -> assertEquals("review", state(remote.repository(), StoreReferences.target(key),
                            directory(key) + DocumentLayout.DOCUMENT_FILE), "saved, in the state of the transition"),
                    () -> assertNotEquals(before, tip(remote.repository(), StoreReferences.target(key)),
                            "a commit above the stored one"),
                    () -> verify(persons));
        }
    }

    @ParameterizedTest(name = "GDR-FORMS-2: beyond the bound of {0}, a former member, a retired tag and a retired"
            + " target that the stored document did not hold are each refused at their field")
    @EnumSource(Beyond.class)
    void newlyEnteredIsRefused(Beyond beyond, @Remote LocalRemote remote) {
        var key = document();
        var leaving = "p-" + Ulid.next();
        var entering = "p-" + Ulid.next();
        PersonDirectory persons = mock(PersonDirectory.class);
        expect(persons.entry(entering)).andReturn(StoreResult.ok(new PersonEntry.FormerMember(entering, Set.of())));
        replay(persons);
        try (var saving = open(remote, persons, retiredCatalogs())) {
            var before = stored(remote, saving, key, beyond, leaving);
            Map<String, Object> withPerson = held(leaving);
            withPerson.put("deputy", entering);
            Map<String, Object> withTag = held(leaving);
            withTag.put("marks", List.of(RETIRED_TAG));
            Map<String, Object> withTarget = held(leaving);
            withTarget.put("contact", RETIRED_TEAM);

            var person = refusedAt(saving.submit(key, withPerson));
            var tag = refusedAt(saving.submit(key, withTag));
            var target = refusedAt(saving.submit(key, withTarget));

            assertAll(
                    () -> assertEquals(invalid("/deputy", TransitionStep.NOT_A_CURRENT_MEMBER), person,
                            "the field that newly holds a former member"),
                    () -> assertEquals(invalid("/marks/0", CatalogReferences.RETIRED_TAG), tag,
                            "the field that newly holds the retired tag, not the one that held it"),
                    () -> assertEquals(invalid("/contact", CatalogReferences.RETIRED_TARGET), target,
                            "the field that newly holds the retired target, not the one that held it"),
                    () -> assertEquals(before, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"),
                    () -> verify(persons));
        }
    }
}
