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
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The person fields of GDR-FORMS-13 at the requirement level, checked by a save through {@link DocumentTransitions}
 * over a {@code git-testing} local remote against the scripted entries of {@link TestPersons}: a newly entered current
 * member saves; a newly entered pseudonym without entry and a newly entered former member are refused {@code INVALID} at
 * the pointer of the field, with nothing saved and the value absent from the detail; a former member the document
 * already holds stays saveable; a directory that is stale ends the save with the passed-on {@code UNAVAILABLE}; and the
 * save of a finalize checks a newly entered value as well, so nothing is finalized.
 * <p>
 * The schema and the message are literals, being the contract; the pseudonyms are generated ULIDs, unique per test, so
 * the directory shared by the tests of the package answers each test alone and no pseudonym appears in a text by
 * chance.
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

    /** The pseudonyms a test scripted, forgotten after it. */
    private final List<String> scripted = new ArrayList<>();

    @TempDir
    Path temp;

    @AfterEach
    void forgetEntries() {
        scripted.forEach(TestPersons::forgetEntry);
    }

    private String pseudonym() {
        String pseudonym = "p-" + Ulid.next();
        scripted.add(pseudonym);
        return pseudonym;
    }

    private static FormSchema schema() {
        return Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json", bytes(SCHEMA)).value());
    }

    private DocumentTransitionsTest.Fixture open(LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var definition = DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(), schema(),
                Workflow.defaultWorkflow(), DocumentTransitionsTest.template());
        return DocumentTransitionsTest.open(temp, remote, definition,
                new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE));
    }

    /** The edits of a complete item, with {@code reviewer} when it is not {@code null}. */
    private static List<GitTreeEdit> item(DocumentKey key, @Nullable String reviewer) {
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("title", "Reviewed");
        data.put("owner", "owner");
        if (reviewer != null) {
            data.put("reviewer", reviewer);
        }
        return List.of(
                new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE,
                        new YamlDocumentCodec(schema()).encode(data)),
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
        TestPersons.member(reviewer);
        try (var fixture = open(remote)) {

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "submit", item(key, reviewer));

            assertAll(
                    () -> performed(result),
                    () -> assertEquals("review", saved(remote, key), "the document is saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-13: a newly entered pseudonym without entry is INVALID at the field, the value not named")
    void unknownPseudonym(@Remote LocalRemote remote) {
        var key = document();
        var reviewer = pseudonym();
        try (var fixture = open(remote)) {

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "submit", item(key, reviewer));

            var refusal = refused(result);
            assertAll(
                    () -> assertEquals(FormsOutcome.INVALID, refusal.outcome(), "invalid"),
                    () -> assertEquals(NOT_A_MEMBER, refusal.findings(), "the pointer of the field"),
                    () -> assertFalse(refusal.detail().orElseThrow().contains(reviewer), "the value is not named"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-13: a newly entered former member is INVALID at the field")
    void newFormerMember(@Remote LocalRemote remote) {
        var key = document();
        var reviewer = pseudonym();
        TestPersons.formerMember(reviewer);
        try (var fixture = open(remote)) {

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "submit", item(key, reviewer));

            var refusal = refused(result);
            assertAll(
                    () -> assertEquals(NOT_A_MEMBER, refusal.findings(), "the pointer of the field"),
                    () -> assertFalse(refusal.detail().orElseThrow().contains(reviewer), "the value is not named"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-13: a former member the document already holds stays saveable")
    void heldFormerMember(@Remote LocalRemote remote) {
        var key = document();
        var reviewer = pseudonym();
        TestPersons.member(reviewer);
        try (var fixture = open(remote)) {
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", item(key, reviewer)));
            TestPersons.formerMember(reviewer);

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "rework", item(key, reviewer));

            assertAll(
                    () -> performed(result),
                    () -> assertEquals("draft", saved(remote, key), "saved with the held value"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-13: a stale directory ends the save with the passed-on UNAVAILABLE")
    void staleDirectory(@Remote LocalRemote remote) {
        var key = document();
        var reviewer = pseudonym();
        TestPersons.unavailable(reviewer);
        try (var fixture = open(remote)) {

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "submit", item(key, reviewer));

            var notPerformed = assertInstanceOf(DocumentTransitions.Result.NotPerformed.class, result,
                    () -> "not performed: " + result.outcome() + " " + result.detail());
            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.UNAVAILABLE), notPerformed.outcome(),
                            "the outcome of the directory passed on"),
                    () -> assertFalse(notPerformed.detail().orElseThrow().contains(reviewer), "the value is not named"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-13: the save of a finalize checks a newly entered value, so nothing is finalized")
    void finalizeChecks(@Remote LocalRemote remote) {
        var key = document();
        var unknown = pseudonym();
        var member = pseudonym();
        TestPersons.member(member);
        try (var fixture = open(remote)) {
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", item(key, null)));
            var mainBefore = tip(remote.repository(), StoreReferences.MAIN);

            var refusedApproval = fixture.perform(AUTHOR, ATTESTATION, key, "approve", item(key, unknown));
            var mainAfterRefusal = tip(remote.repository(), StoreReferences.MAIN);
            var approved = fixture.perform(AUTHOR, ATTESTATION, key, "approve", item(key, member));

            assertAll(
                    () -> assertEquals(NOT_A_MEMBER, refused(refusedApproval).findings(), "the pointer of the field"),
                    () -> assertEquals(mainBefore, mainAfterRefusal, "nothing finalized"),
                    () -> performed(approved),
                    () -> assertEquals("approved", saved(remote, key), "a current member finalizes"));
        }
    }
}
