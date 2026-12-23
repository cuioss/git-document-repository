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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.commit;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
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

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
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
import org.eclipse.jgit.lib.ObjectId;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The person fields of GDR-FORMS-13 on the paths beside a transition save, each over a {@code git-testing} local
 * remote against an EasyMock {@link PersonDirectory} that expects the lookups of its case and is verified: the
 * {@code complete} and the {@code reopen} of a stage refuse a newly entered pseudonym without entry as
 * {@code INVALID} at the pointer of the field, for {@code complete} a field of the part of its stage, which it takes
 * from the draft, and end with the passed-on {@code UNAVAILABLE} of a stale directory;
 * the first save of an entry of a numbered kind checks the value its draft holds, since the tip holds no entry yet,
 * so a person who left in the meantime refuses it; and a resumed finalize asks the directory for nothing, because
 * every value of the saved commit counts as held, also one a commit written outside {@link DocumentTransitions}
 * brought.
 * <p>
 * The schemas and the message are literals, being the contract; the pseudonyms are generated ULIDs.
 */
@DisplayName("Person fields checked on every path (GDR-FORMS-13)")
class PersonFieldPathsTest {

    /** A staged schema with the person field {@code reviewer} and the person field {@code assessor} of a part. */
    private static final String STAGED_SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"title": {"type": "string"}, "owner": {"type": "string"}, "state": {"type": "string"},
                            "reviewer": {"type": "string", "format": "gdr-person"},
                            "triage": {"type": "object", "gdr-split": true,
                                       "properties": {"relevant": {"type": "boolean"},
                                                      "assessor": {"type": "string", "format": "gdr-person"}}}}}
            """;

    private static final Caller AUTHOR = TestPersons.caller("p-author");

    private static final String NOT_A_MEMBER = "person: not a current member";

    @TempDir
    Path temp;

    private static String pseudonym() {
        return "p-" + Ulid.next();
    }

    /** The answer of a directory for a pseudonym it holds no entry for. */
    private static StoreResult<PersonEntry> noEntry() {
        return StoreResult.passOn(GitResult.of(GitOutcome.NOT_FOUND, "no such entry"));
    }

    private static StoreResult<PersonEntry> stale() {
        return StoreResult.of(StoreOutcome.UNAVAILABLE, "the directory is stale");
    }

    private static FormSchema stagedSchema() {
        return Objects.requireNonNull(FormSchema.parse("schemas/staged.schema.json", bytes(STAGED_SCHEMA)).value());
    }

    private static FormSchema itemSchema() {
        return Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json",
                bytes(PersonFieldCheckTest.SCHEMA)).value());
    }

    private static DocumentTransitions.Definition staged() {
        var workflow = Workflow.parse("workflows/staged.yaml", bytes(StageOperationsTest.TRANSITIONS + """
                stages:
                  - { name: triage, part: triage }
                """));
        return DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(), stagedSchema(),
                Objects.requireNonNull(workflow.value(), "the workflow"),
                Objects.requireNonNull(DocumentTemplate.parse("templates/staged.adoc.tpl", bytes("= {{title}}\n"))
                        .value(), "the template"));
    }

    /** The fixture of {@link DocumentTransitionsTest} and transitions over it whose person fields a double decides. */
    private record Checking(DocumentTransitionsTest.Fixture fixture, DocumentTransitions transitions)
            implements AutoCloseable {

        @Override
        public void close() {
            fixture.close();
        }
    }

    private Checking open(LocalRemote remote, DocumentTransitions.Definition definition, PersonDirectory persons,
            TestSigning signing) {
        var fixture = DocumentTransitionsTest.open(temp, remote, definition, signing);
        value(fixture.writer().fetch());
        var links = DocumentTransitionsTest.links(temp, remote, definition.kind(), fixture.index());
        return new Checking(fixture, new DocumentTransitions(fixture.writer(), fixture.bareClone(), definition, links,
                persons, DocumentTransitionsTest.VERIFY_EVERY));
    }

    private static byte[] fields(FormSchema schema, @Nullable String state, @Nullable String reviewer) {
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("title", "Reviewed");
        data.put("owner", "owner");
        if (reviewer != null) {
            data.put("reviewer", reviewer);
        }
        if (state != null) {
            data.put("gdr", Map.of("state", state));
        }
        return new YamlDocumentCodec(schema).encode(data);
    }

    private static byte[] triage(Map<String, @Nullable Object> content) {
        return new YamlDocumentCodec(stagedSchema()).part("triage").encode(new LinkedHashMap<>(content));
    }

    /** Seeds {@code main} and a staged document in {@code draft} whose triage is completed or open. */
    private static ObjectId seedStaged(LocalRemote remote, DocumentKey key, boolean completed) {
        var main = seedMain(remote);
        Map<String, @Nullable Object> part = new LinkedHashMap<>();
        part.put("relevant", true);
        if (completed) {
            part.put("gdr", Map.of(Stages.COMPLETION, Map.of("at", "2026-12-01T09:00:00Z", "by",
                    StageOperationsTest.OTHER)));
        }
        return commit(remote.repository(), StoreReferences.target(key), Map.of(
                directory(key) + DocumentLayout.DOCUMENT_FILE, fields(stagedSchema(), "draft", null),
                directory(key) + "parts/triage.yaml", triage(part)), main);
    }

    private static DocumentTransitions.Change assessor(DocumentKey key, String pseudonym) {
        Map<String, @Nullable Object> part = new LinkedHashMap<>();
        part.put("relevant", true);
        part.put("assessor", pseudonym);
        return DocumentTransitions.Change.of(List.of(new GitTreeEdit.Put(directory(key) + "parts/triage.yaml",
                triage(part))), "Name the assessor");
    }

    private static DocumentTransitions.Change reviewer(DocumentKey key, String pseudonym) {
        return DocumentTransitions.Change.of(List.of(new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE,
                fields(stagedSchema(), null, pseudonym))), "Name the reviewer");
    }

    private static DocumentTransitions.Result.Refused refused(DocumentTransitions.Result result) {
        return assertInstanceOf(DocumentTransitions.Result.Refused.class, result,
                () -> "refused: " + result.outcome() + " " + result.detail());
    }

    private static DocumentTransitions.Result.NotPerformed notPerformed(DocumentTransitions.Result result) {
        return assertInstanceOf(DocumentTransitions.Result.NotPerformed.class, result,
                () -> "not performed: " + result.outcome() + " " + result.detail());
    }

    private static ValidationResult.Invalid notAMember(String pointer) {
        return new ValidationResult.Invalid(List.of(new Violation(pointer, NOT_A_MEMBER)));
    }

    @Test
    @DisplayName("GDR-FORMS-13: complete refuses a newly entered pseudonym without entry, INVALID at the field of the part")
    void completeChecks(@Remote LocalRemote remote) {
        var key = document();
        var working = seedStaged(remote, key, false);
        var unknown = pseudonym();
        PersonDirectory persons = mock(PersonDirectory.class);
        expect(persons.entry(unknown)).andReturn(noEntry());
        replay(persons);
        try (var checking = open(remote, staged(), persons, new TestSigning(Integer.MAX_VALUE))) {
            // complete takes the part of its stage from the draft, so the value is entered by a draft save before
            var drafted = checking.transitions().perform(AUTHOR, ATTESTATION, key, "edit", assessor(key, unknown));

            var result = checking.transitions().complete(AUTHOR, ATTESTATION, key, "triage",
                    DocumentTransitions.Change.of(List.of(), "Complete triage"));

            var refusal = refused(result);
            assertAll(
                    () -> assertInstanceOf(DocumentTransitions.Result.Performed.class, drafted, "the draft is written"),
                    () -> assertEquals(FormsOutcome.INVALID, refusal.outcome(), "invalid"),
                    () -> assertEquals(notAMember("/triage/assessor"), refusal.findings(), "the pointer of the field"),
                    () -> assertFalse(refusal.detail().orElseThrow().contains(unknown), "the value is not named"),
                    () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"),
                    () -> verify(persons));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-13: reopen refuses a newly entered pseudonym without entry, INVALID at the field")
    void reopenChecks(@Remote LocalRemote remote) {
        var key = document();
        var working = seedStaged(remote, key, true);
        var unknown = pseudonym();
        PersonDirectory persons = mock(PersonDirectory.class);
        expect(persons.entry(unknown)).andReturn(noEntry());
        replay(persons);
        try (var checking = open(remote, staged(), persons, new TestSigning(Integer.MAX_VALUE))) {

            var result = checking.transitions().reopen(AUTHOR, ATTESTATION, key, "triage", reviewer(key, unknown));

            var refusal = refused(result);
            assertAll(
                    () -> assertEquals(FormsOutcome.INVALID, refusal.outcome(), "invalid"),
                    () -> assertEquals(notAMember("/reviewer"), refusal.findings(), "the pointer of the field"),
                    () -> assertFalse(refusal.detail().orElseThrow().contains(unknown), "the value is not named"),
                    () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"),
                    () -> verify(persons));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-13: a stale directory ends complete with the passed-on UNAVAILABLE")
    void completeWithStaleDirectory(@Remote LocalRemote remote) {
        var key = document();
        var working = seedStaged(remote, key, false);
        var entered = pseudonym();
        PersonDirectory persons = mock(PersonDirectory.class);
        expect(persons.entry(entered)).andReturn(stale());
        replay(persons);
        try (var checking = open(remote, staged(), persons, new TestSigning(Integer.MAX_VALUE))) {
            var drafted = checking.transitions().perform(AUTHOR, ATTESTATION, key, "edit", assessor(key, entered));

            var result = notPerformed(checking.transitions().complete(AUTHOR, ATTESTATION, key, "triage",
                    DocumentTransitions.Change.of(List.of(), "Complete triage")));

            assertAll(
                    () -> assertInstanceOf(DocumentTransitions.Result.Performed.class, drafted, "the draft is written"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.UNAVAILABLE), result.outcome(),
                            "the outcome of the directory passed on"),
                    () -> assertFalse(result.detail().orElseThrow().contains(entered), "the value is not named"),
                    () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"),
                    () -> verify(persons));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-13: a stale directory ends reopen with the passed-on UNAVAILABLE")
    void reopenWithStaleDirectory(@Remote LocalRemote remote) {
        var key = document();
        var working = seedStaged(remote, key, true);
        var entered = pseudonym();
        PersonDirectory persons = mock(PersonDirectory.class);
        expect(persons.entry(entered)).andReturn(stale());
        replay(persons);
        try (var checking = open(remote, staged(), persons, new TestSigning(Integer.MAX_VALUE))) {

            var result = notPerformed(checking.transitions().reopen(AUTHOR, ATTESTATION, key, "triage",
                    reviewer(key, entered)));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.UNAVAILABLE), result.outcome(),
                            "the outcome of the directory passed on"),
                    () -> assertFalse(result.detail().orElseThrow().contains(entered), "the value is not named"),
                    () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"),
                    () -> verify(persons));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-13: the first save of a numbered entry checks the value its draft holds, so a person who left refuses it")
    void numberedFirstSaveChecksTheDraft(@Remote LocalRemote remote) {
        seedMain(remote);
        var kind = DocumentTransitionsTest.numbered();
        var draft = RunningNumbers.newKey(kind);
        var departed = pseudonym();
        // the draft save is no save of the store and asks nothing; the first save asks once and is answered
        // with the entry of a person who left after the draft was written
        PersonDirectory persons = mock(PersonDirectory.class);
        expect(persons.entry(departed)).andReturn(StoreResult.ok(new PersonEntry.FormerMember(departed,
                Set.of())));
        replay(persons);
        var definition = DocumentTransitionsTest.defined(kind, itemSchema(), Workflow.defaultWorkflow(), null);
        try (var checking = open(remote, definition, persons, new TestSigning(Integer.MAX_VALUE))) {
            var drafted = checking.transitions().perform(AUTHOR, ATTESTATION, draft, "edit",
                    DocumentTransitions.Change.of(List.of(new GitTreeEdit.Put(directory(draft)
                            + DocumentLayout.DOCUMENT_FILE, fields(itemSchema(), null, departed))), "Draft"));

            var result = checking.transitions().perform(AUTHOR, ATTESTATION, draft, "submit",
                    DocumentTransitions.Change.of(List.of(), "Submit"));

            var refusal = refused(result);
            assertAll(
                    () -> assertInstanceOf(DocumentTransitions.Result.Performed.class, drafted, "the draft is written"),
                    () -> assertEquals(FormsOutcome.INVALID, refusal.outcome(), "invalid"),
                    () -> assertEquals(notAMember("/reviewer"), refusal.findings(), "the pointer of the field"),
                    () -> assertFalse(refusal.detail().orElseThrow().contains(departed), "the value is not named"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(draft)),
                            "no entry saved and no number allocated"),
                    () -> verify(persons));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-13: a resumed finalize asks the directory for nothing, also for a person of its tip no directory was asked about")
    void resumedFinalizeAsksNothing(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var summary = directory(key) + "narrative/summary.adoc";
        var unchecked = pseudonym();
        // a writer outside DocumentTransitions enters review, then the state a finalize saves, with a person
        // no directory was asked about
        var inReview = commit(remote.repository(), target, Map.of(document, fields(itemSchema(), "review", null),
                summary, bytes("A summary.\n")), main);
        var saved = DocumentTransitionsTest.savedThrough(remote.repository(), target, "approve",
                Map.of(document, fields(itemSchema(), "approved", unchecked), summary, bytes("A summary.\n")),
                inReview);
        PersonDirectory persons = mock(PersonDirectory.class);
        replay(persons);
        var definition = DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(), itemSchema(),
                Workflow.defaultWorkflow(), DocumentTransitionsTest.template());
        try (var checking = open(remote, definition, persons, new TestSigning(Integer.MAX_VALUE))) {

            var result = checking.transitions().perform(AUTHOR, ATTESTATION, key, "approve",
                    DocumentTransitions.Change.of(List.of(), "Approve"));

            var performed = assertInstanceOf(DocumentTransitions.Result.Performed.class, result,
                    () -> "performed: " + result.outcome() + " " + result.detail());
            assertAll(
                    () -> assertEquals(1, Objects.requireNonNull(performed.version()).number(),
                            "the saved state is finalized as v1"),
                    () -> assertEquals(List.of(main, saved), DocumentTransitionsTest.parents(remote.repository(),
                            ObjectId.fromString(performed.commitId())), "the commit written outside is merged"),
                    () -> verify(persons));
        }
    }
}
