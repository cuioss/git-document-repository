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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.state;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.easymock.EasyMock.mock;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.SaveReceipt;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The operations {@code complete} and {@code reopen} of a stage and the per-attempt stage checks of every save
 * (GDR-FORMS-5, GDR-FORMS-2, GDR-NFR-3) against a {@code git-testing} local remote: {@code complete} writes
 * {@code completion: {at, by}} with the pseudonym into the part, as the author's draft holds it, in one save commit
 * ({@code reopen} keeps the draft's part as well) and is refused while a predecessor is
 * open ({@code STAGES_OPEN}), for a stage that does not apply, is completed or is unknown, and while a mandatory field of
 * the part is missing (pointers of the part only); a predecessor that does not apply counts as done; {@code reopen}
 * removes {@code completion}; a completed part and its fragment are read-only until reopened, also while the stage's
 * {@code when} does not hold, and a part without completion stays editable then; {@code completion} cannot
 * be forged or removed by an ordinary save; and a concurrent save between two attempts is re-checked on the new tip.
 * <p>
 * The schema, the workflow, the template, the outcomes and the details are literals, being the contract; the keys are
 * generated ULIDs.
 */
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("DocumentTransitions, the stage operations (GDR-FORMS-5)")
class StageOperationsTest {

    static final Caller AUTHOR = TestPersons.caller("p-author");

    /** The pseudonym of the author of a completion written by the fixtures, never the author of a test. */
    static final String OTHER = "p-other";

    /**
     * The split parts {@code triage}, {@code assessment} (mandatory {@code finding}) and {@code response} (mandatory
     * {@code answer}); a part accepts {@code completion}, as every part of a stage must.
     */
    static final String SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"title": {"type": "string"}, "owner": {"type": "string"}, "state": {"type": "string"},
                            "triage": {"type": "object", "gdr-split": true,
                                       "properties": {"relevant": {"type": "boolean"}}},
                            "assessment": {"type": "object", "gdr-split": true,
                                           "properties": {"finding": {"type": "string"}}, "required": ["finding"]},
                            "response": {"type": "object", "gdr-split": true,
                                         "properties": {"answer": {"type": "string"}}, "required": ["answer"]}}}
            """;

    /** A template that inserts the narrative fragment of the stage {@code assessment}. */
    static final String TEMPLATE = """
            = {{title}}

            {{>assessment-notes}}
            """;

    /** The path of the narrative fragment of the stage {@code assessment}, below the directory of a document. */
    static final String NOTES = "narrative/assessment-notes.adoc";

    @TempDir
    Path temp;

    /** The state {@code approved} of {@link #TRANSITIONS}, which no transition leaves. */
    static final String APPROVED = "state approved terminal done success\n";

    /**
     * The body of the unit of the workflows ({@link TestWorkflow#text}): its states and transitions; no transition
     * requires identity verification. It ends with {@link #APPROVED}.
     */
    static final String TRANSITIONS = """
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
                link next store [noop] ()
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
                link next approve [noop] ()
                    mechanism finalize
                    step-up no
                    do doc.perform
                        performed -> approved

            """ + APPROVED;

    /**
     * The workflow: {@code store} saves without leaving the initial state, so it checks no {@code required};
     * {@code submit} leaves it and {@code approve} finalizes; triage always applies, assessment after triage when
     * triage found the case relevant, response after assessment.
     *
     * @param verifyTriage whether the {@code complete} of triage requires identity verification
     */
    static TestWorkflow workflow(boolean verifyTriage) {
        return workflow(TRANSITIONS, verifyTriage);
    }

    /**
     * The stages of {@link #workflow(boolean)} over other states and transitions.
     *
     * @param transitions  the body of the unit, in the form of {@link #TRANSITIONS}
     * @param verifyTriage whether the {@code complete} of triage requires identity verification
     */
    static TestWorkflow workflow(String transitions, boolean verifyTriage) {
        return TestWorkflow.of(transitions, stages(verifyTriage));
    }

    /**
     * The stages of {@link #workflow(boolean)}, the content of their file.
     *
     * @param verifyTriage whether the {@code complete} of triage requires identity verification
     */
    static String stages(boolean verifyTriage) {
        String triage = verifyTriage ? "  - { name: triage, part: triage, complete: { step-up: true } }\n"
                : "  - { name: triage, part: triage }\n";
        return """
                stages:
                """ + triage + """
                  - name: assessment
                    part: assessment
                    after: [triage]
                    when: { field: /triage/relevant, equals: true }
                    narrative: [assessment-notes]
                  - { name: response, part: response, after: [assessment] }
                """;
    }

    static FormSchema schema() {
        return Objects.requireNonNull(FormSchema.parse("schemas/staged.schema.json", bytes(SCHEMA)).value());
    }

    static DocumentDefinition definition(boolean verifyTriage) {
        return definition(workflow(verifyTriage));
    }

    static DocumentDefinition definition(TestWorkflow workflow) {
        return DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(), schema(), workflow,
                Objects.requireNonNull(DocumentTemplate.parse("templates/staged.adoc.tpl", bytes(TEMPLATE)).value()));
    }

    /** A part with {@code completion} written by {@link #OTHER}. */
    static Map<String, Object> completed(Map<String, Object> part) {
        Map<String, Object> copy = new LinkedHashMap<>(part);
        copy.put("gdr", Map.of(Stages.COMPLETION, Map.of("at", "2026-12-01T09:00:00Z", "by", OTHER)));
        return copy;
    }

    /** Whether a part holds a completion under the reserved key. */
    static boolean hasCompletion(Map<?, ?> part) {
        return part.get("gdr") instanceof Map<?, ?> reserved && reserved.containsKey(Stages.COMPLETION);
    }

    /** The completion a part holds under the reserved key, or {@code null}. */
    static @Nullable Object completionOf(Map<?, ?> part) {
        return part.get("gdr") instanceof Map<?, ?> reserved ? reserved.get(Stages.COMPLETION) : null;
    }

    static byte[] part(String property, Map<String, Object> content) {
        return new YamlDocumentCodec(schema()).part(property).encode(new LinkedHashMap<>(content));
    }

    /**
     * Seeds {@code main} and a document in {@code draft} on its working branch with the given parts ({@code null}
     * left out) and the fragment of the assessment.
     *
     * @return the commit of the working branch
     */
    static ObjectId seed(LocalRemote remote, DocumentKey key, @Nullable Map<String, Object> triage,
            @Nullable Map<String, Object> assessment, @Nullable Map<String, Object> response) {
        return seed(remote, key, "draft", triage, assessment, response);
    }

    /**
     * Seeds {@code main} and a document in a state on its working branch with the given parts ({@code null} left out)
     * and the fragment of the assessment.
     *
     * @return the commit of the working branch
     */
    static ObjectId seed(LocalRemote remote, DocumentKey key, String state, @Nullable Map<String, Object> triage,
            @Nullable Map<String, Object> assessment, @Nullable Map<String, Object> response) {
        var main = seedMain(remote);
        Map<String, byte[]> files = DocumentTransitionsTest.stored(directory(key) + DocumentLayout.DOCUMENT_FILE,
                "A title", "owner", state);
        files.put(directory(key) + NOTES, bytes("Notes.\n"));
        if (triage != null) {
            files.put(directory(key) + "parts/triage.yaml", part("triage", triage));
        }
        if (assessment != null) {
            files.put(directory(key) + "parts/assessment.yaml", part("assessment", assessment));
        }
        if (response != null) {
            files.put(directory(key) + "parts/response.yaml", part("response", response));
        }
        return commit(remote.repository(), StoreReferences.target(key), files, main);
    }

    /** The part of a document on the remote working branch, empty when it holds none. */
    static Map<String, @Nullable Object> partOnRemote(LocalRemote remote, DocumentKey key, String property) {
        String content = files(remote.repository(), StoreReferences.target(key)).get(directory(key) + "parts/" + property
                + ".yaml");
        return content == null ? Map.of()
                : value(new YamlDocumentCodec(schema()).part(property).decode(bytes(content)));
    }

    private Fixture open(LocalRemote remote) {
        var fixture = DocumentTransitionsTest.open(temp, remote, definition(false),
                new TestSigning(Integer.MAX_VALUE));
        value(fixture.writer().fetch());
        return fixture;
    }

    private static DocumentTransitions.Change change(List<GitTreeEdit> edits) {
        return DocumentTransitions.Change.of(edits, "Stage operation");
    }

    private static Result complete(Fixture fixture, DocumentKey key, String stage) {
        return fixture.transitions().complete(AUTHOR, ATTESTATION, key, stage, change(List.of()));
    }

    private static Result reopen(Fixture fixture, DocumentKey key, String stage) {
        return fixture.transitions().reopen(AUTHOR, ATTESTATION, key, stage, change(List.of()));
    }

    private static Result store(Fixture fixture, DocumentKey key, GitTreeEdit edit) {
        return fixture.perform(AUTHOR, ATTESTATION, key, "store", List.of(edit));
    }

    /** Writes an edit as the author's draft with the intermediate-save {@code edit}. */
    private static Result edit(Fixture fixture, DocumentKey key, GitTreeEdit edit) {
        return fixture.perform(AUTHOR, ATTESTATION, key, "edit", List.of(edit));
    }

    private static Result.Performed performed(Result result) {
        return assertInstanceOf(Result.Performed.class, result,
                () -> "performed: " + result.outcome() + " " + result.detail());
    }

    private static @Nullable ObjectId parent(Repository repository, @Nullable ObjectId commit) {
        try (RevWalk walk = new RevWalk(repository)) {
            var parsed = walk.parseCommit(Objects.requireNonNull(commit, "a commit"));
            return parsed.getParentCount() == 1 ? parsed.getParent(0).getId() : null;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5, GDR-NFR-3: complete writes completion at and by the pseudonym in one save commit")
    void completeWritesCompletion(@Remote LocalRemote remote) {
        var key = document();
        var seeded = seed(remote, key, Map.of("relevant", true), null, null);
        try (var fixture = open(remote)) {

            var result = performed(complete(fixture, key, "triage"));

            var saved = tip(remote.repository(), StoreReferences.target(key));
            var triage = partOnRemote(remote, key, "triage");
            Map<?, ?> completion = assertInstanceOf(Map.class, completionOf(triage), "completion written");
            assertAll(
                    () -> assertEquals(saved, ObjectId.fromString(result.commitId()), "the save commit"),
                    () -> assertEquals(seeded, parent(remote.repository(), saved), "one commit on the seed"),
                    () -> assertEquals(true, triage.get("relevant"), "the part of the tip kept"),
                    () -> assertEquals(TestPersons.pseudonymOf(AUTHOR), completion.get("by"), "by is the pseudonym"),
                    () -> assertTrue(String.valueOf(completion.get("at"))
                            .matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z"), "at in UTC to the second"),
                    () -> assertEquals("draft", state(remote.repository(), StoreReferences.target(key),
                            directory(key) + DocumentLayout.DOCUMENT_FILE), "the state kept"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: complete is refused while a predecessor is open, with STAGES_OPEN naming it")
    void refusedWhilePredecessorOpen(@Remote LocalRemote remote) {
        var key = document();
        var seeded = seed(remote, key, Map.of("relevant", true), Map.of("finding", "x"), null);
        try (var fixture = open(remote)) {

            var result = complete(fixture, key, "assessment");

            assertAll(
                    () -> assertEquals(new Result.NotPerformed(FormsOutcome.STAGES_OPEN, "stages: open: triage"),
                            result, "the open predecessor named"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-27: complete with a caller's put by blob id of the part ends MALFORMED, nothing written")
    void putByBlobIdOfThePartIsRefused(@Remote LocalRemote remote) {
        var key = document();
        var seeded = seed(remote, key, Map.of("relevant", true), null, null);
        var put = new GitTreeEdit.PutBlob(directory(key) + "parts/triage.yaml",
                DocumentTransitionsTest.blobId(part("triage", Map.of("relevant", false))));
        try (var fixture = open(remote)) {

            var result = fixture.transitions().complete(AUTHOR, ATTESTATION, key, "triage", change(List.of(put)));

            assertAll(
                    () -> assertEquals(new Result.NotPerformed(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                            DocumentTransitionsTest.RAW_BLOB), result, "the store's refusal of the put by blob id"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key))),
                            "no draft written"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: complete is refused for an unknown, a not applicable and a completed stage")
    void refusedStages(@Remote LocalRemote remote) {
        var key = document();
        var seeded = seed(remote, key, completed(Map.of("relevant", false)), Map.of("finding", "x"), null);
        try (var fixture = open(remote)) {

            var unknown = complete(fixture, key, "unknown");
            var notApplicable = complete(fixture, key, "assessment");
            var alreadyCompleted = complete(fixture, key, "triage");
            var notCompleted = reopen(fixture, key, "assessment");

            assertAll(
                    () -> assertEquals(new Result.NotPerformed(FormsOutcome.TRANSITION_REFUSED,
                            "stage: not in the workflow"), unknown, "a stage the workflow does not have"),
                    () -> assertEquals(new Result.NotPerformed(FormsOutcome.TRANSITION_REFUSED,
                            "stage: does not apply"), notApplicable, "its when does not hold"),
                    () -> assertEquals(new Result.NotPerformed(FormsOutcome.TRANSITION_REFUSED,
                            "stage: already completed"), alreadyCompleted, "its part holds completion"),
                    () -> assertEquals(new Result.NotPerformed(FormsOutcome.TRANSITION_REFUSED,
                            "stage: not completed"), notCompleted, "reopen of a part without completion"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-2: complete is refused while a mandatory field of the part is missing, pointers of the part only")
    void refusedWhileMandatoryFieldMissing(@Remote LocalRemote remote) {
        var key = document();
        var seeded = seed(remote, key, completed(Map.of("relevant", true)), Map.of(), Map.of());
        try (var fixture = open(remote)) {

            var result = complete(fixture, key, "assessment");

            assertAll(
                    () -> assertEquals(new Result.Refused(new ValidationResult.MandatoryFieldsMissing(
                                    List.of("/assessment/finding"))), result,
                            "the missing field of the part, not /response/answer of another part"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a stage after a predecessor that does not apply is completed")
    void predecessorNotApplicableCountsAsDone(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, completed(Map.of("relevant", false)), null, Map.of("answer", "y"));
        try (var fixture = open(remote)) {

            performed(complete(fixture, key, "response"));

            assertTrue(hasCompletion(partOnRemote(remote, key, "response")),
                    "response completed while assessment does not apply");
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: reopen removes completion in a save and keeps the part")
    void reopenRemovesCompletion(@Remote LocalRemote remote) {
        var key = document();
        var seeded = seed(remote, key, completed(Map.of("relevant", true)), null, null);
        try (var fixture = open(remote)) {

            performed(reopen(fixture, key, "triage"));

            var saved = tip(remote.repository(), StoreReferences.target(key));
            assertAll(
                    () -> assertEquals(Map.of("relevant", true), partOnRemote(remote, key, "triage"),
                            "completion removed, the part kept"),
                    () -> assertEquals(seeded, parent(remote.repository(), saved), "one save commit"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: complete with a receipt leaves the written commit in it when a listener throws after the push")
    void completeLeavesTheCommitInTheReceipt(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, Map.of("relevant", true), null, null);
        var thrown = new IllegalStateException("listener");
        try (var fixture = open(remote)) {
            var receipt = new SaveReceipt();
            var transitions = fixture.transitions();
            var operation = change(List.of());
            IllegalStateException failure;
            try (var onTarget = fixture.writer().subscribe(StoreReferences.target(key), (branch, commitId) -> {
                     throw thrown;
                 })) {
                failure = assertThrows(IllegalStateException.class,
                        () -> transitions.complete(AUTHOR, ATTESTATION, key, "triage", operation, receipt),
                        "the exception of the listener replaces the result");
            }

            var saved = Objects.requireNonNull(tip(remote.repository(), StoreReferences.target(key)), "the target");
            assertAll(
                    () -> assertSame(thrown, failure, "the exception passes unchanged"),
                    () -> assertTrue(hasCompletion(partOnRemote(remote, key, "triage")),
                            "the completion was saved"),
                    () -> assertEquals(Optional.of(saved.name()), receipt.commitId(), "the written commit"),
                    () -> assertEquals(Optional.of(key), receipt.key(), "the key of the operation"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-10: reopen with a receipt leaves the written commit in it when a listener throws after the push")
    void reopenLeavesTheCommitInTheReceipt(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, completed(Map.of("relevant", true)), null, null);
        var thrown = new IllegalStateException("listener");
        try (var fixture = open(remote)) {
            var receipt = new SaveReceipt();
            var transitions = fixture.transitions();
            var operation = change(List.of());
            IllegalStateException failure;
            try (var onTarget = fixture.writer().subscribe(StoreReferences.target(key), (branch, commitId) -> {
                     throw thrown;
                 })) {
                failure = assertThrows(IllegalStateException.class,
                        () -> transitions.reopen(AUTHOR, ATTESTATION, key, "triage", operation, receipt),
                        "the exception of the listener replaces the result");
            }

            var saved = Objects.requireNonNull(tip(remote.repository(), StoreReferences.target(key)), "the target");
            assertAll(
                    () -> assertSame(thrown, failure, "the exception passes unchanged"),
                    () -> assertEquals(Map.of("relevant", true), partOnRemote(remote, key, "triage"),
                            "the reopen was saved"),
                    () -> assertEquals(Optional.of(saved.name()), receipt.commitId(), "the written commit"),
                    () -> assertEquals(Optional.of(key), receipt.key(), "the key of the operation"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: complete keeps the draft's edits of the part and adds completion")
    void completeKeepsDraftEditsOfPart(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, Map.of("relevant", false), null, null);
        try (var fixture = open(remote)) {
            performed(edit(fixture, key, new GitTreeEdit.Put(directory(key) + "parts/triage.yaml",
                    part("triage", Map.of("relevant", true)))));

            performed(complete(fixture, key, "triage"));

            var triage = partOnRemote(remote, key, "triage");
            Map<?, ?> completion = assertInstanceOf(Map.class, completionOf(triage), "completion written");
            assertAll(
                    () -> assertEquals(true, triage.get("relevant"), "the draft's edit of the part saved"),
                    () -> assertEquals(TestPersons.pseudonymOf(AUTHOR), completion.get("by"), "by is the pseudonym"),
                    () -> assertTrue(completion.containsKey("at"), "at written"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: reopen keeps the draft's edits of the part and removes completion")
    void reopenKeepsDraftEditsOfPart(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, completed(Map.of("relevant", true)), null, null);
        try (var fixture = open(remote)) {
            performed(edit(fixture, key, new GitTreeEdit.Put(directory(key) + "parts/triage.yaml",
                    part("triage", Map.of("relevant", false)))));

            performed(reopen(fixture, key, "triage"));

            assertEquals(Map.of("relevant", false), partOnRemote(remote, key, "triage"),
                    "the draft's edit of the part saved, completion removed");
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5, GDR-FORMS-2: complete checks the mandatory fields of the part the draft holds")
    void completeChecksMandatoryFieldsOfDraftPart(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, completed(Map.of("relevant", true)), Map.of(), Map.of());
        try (var fixture = open(remote)) {
            performed(edit(fixture, key, new GitTreeEdit.Put(directory(key) + "parts/assessment.yaml",
                    part("assessment", Map.of("finding", "x")))));

            performed(complete(fixture, key, "assessment"));

            var assessment = partOnRemote(remote, key, "assessment");
            assertAll(
                    () -> assertEquals("x", assessment.get("finding"), "the field the draft supplied saved"),
                    () -> assertTrue(hasCompletion(assessment), "assessment completed"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a save that changes a completed part is refused, and succeeds after reopening")
    void completedPartIsReadOnly(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, completed(Map.of("relevant", true)), null, null);
        var changed = new GitTreeEdit.Put(directory(key) + "parts/triage.yaml", part("triage",
                completed(Map.of("relevant", false))));
        try (var fixture = open(remote)) {

            var refused = store(fixture, key, changed);
            performed(reopen(fixture, key, "triage"));
            var afterReopen = store(fixture, key, new GitTreeEdit.Put(directory(key) + "parts/triage.yaml",
                    part("triage", Map.of("relevant", false))));

            assertAll(
                    () -> assertEquals(new Result.Refused(new ValidationResult.Invalid(List.of(
                            new Violation("/triage", StageChecks.READ_ONLY)))), refused, "read-only until reopened"),
                    () -> performed(afterReopen),
                    () -> assertEquals(Map.of("relevant", false), partOnRemote(remote, key, "triage"),
                            "changed after reopening"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a save that changes a fragment of a completed stage is refused")
    void completedFragmentIsReadOnly(@Remote LocalRemote remote) {
        var key = document();
        var seeded = seed(remote, key, completed(Map.of("relevant", true)), completed(Map.of("finding", "x")),
                null);
        try (var fixture = open(remote)) {

            var refused = store(fixture, key, new GitTreeEdit.Put(directory(key) + NOTES, bytes("Changed notes.\n")));

            assertAll(
                    () -> assertEquals(new Result.Refused(new ValidationResult.Invalid(List.of(
                                    new Violation("/assessment", StageChecks.READ_ONLY)))), refused,
                            "the fragment of the completed assessment"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a completed part stays read-only while its when does not hold, until reopened")
    void completedPartStaysReadOnlyWhileWhenDoesNotHold(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, Map.of("relevant", true), completed(Map.of("finding", "x")), null);
        var partPath = directory(key) + "parts/assessment.yaml";
        try (var fixture = open(remote)) {

            var conditionFalse = store(fixture, key, new GitTreeEdit.Put(directory(key) + "parts/triage.yaml",
                    part("triage", Map.of("relevant", false))));
            var partRefused = store(fixture, key, new GitTreeEdit.Put(partPath,
                    part("assessment", completed(Map.of("finding", "changed")))));
            var fragmentRefused = store(fixture, key, new GitTreeEdit.Put(directory(key) + NOTES,
                    bytes("Changed notes.\n")));
            var reopened = reopen(fixture, key, "assessment");
            var afterReopen = store(fixture, key, new GitTreeEdit.Put(partPath,
                    part("assessment", Map.of("finding", "changed"))));

            var readOnly = new Result.Refused(new ValidationResult.Invalid(List.of(
                    new Violation("/assessment", StageChecks.READ_ONLY))));
            assertAll(
                    () -> performed(conditionFalse),
                    () -> assertEquals(readOnly, partRefused, "the part of the completed stage whose when is false"),
                    () -> assertEquals(readOnly, fragmentRefused,
                            "the fragment of the completed stage whose when is false"),
                    () -> performed(reopened),
                    () -> performed(afterReopen),
                    () -> assertEquals(Map.of("finding", "changed"), partOnRemote(remote, key, "assessment"),
                            "changed after reopening"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a part without completion stays editable while its when does not hold")
    void partWithoutCompletionEditableWhileWhenDoesNotHold(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, Map.of("relevant", false), Map.of("finding", "x"), null);
        try (var fixture = open(remote)) {

            var saved = store(fixture, key, new GitTreeEdit.Put(directory(key) + "parts/assessment.yaml",
                    part("assessment", Map.of("finding", "changed"))));

            assertAll(
                    () -> performed(saved),
                    () -> assertEquals(Map.of("finding", "changed"), partOnRemote(remote, key, "assessment"),
                            "the part of a stage that does not apply, without completion, saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a save that forges or removes completion is refused")
    void completionWrittenByOperationsOnly(@Remote LocalRemote remote) {
        var open = document();
        var done = document();
        seed(remote, open, Map.of("relevant", true), null, null);
        var main = tip(remote.repository(), StoreReferences.MAIN);
        Map<String, byte[]> doneFiles = new LinkedHashMap<>();
        doneFiles.putAll(DocumentTransitionsTest.stored(directory(done) + DocumentLayout.DOCUMENT_FILE, "A title",
                "owner", "draft"));
        doneFiles.put(directory(done) + NOTES, bytes("Notes.\n"));
        doneFiles.put(directory(done) + "parts/triage.yaml", part("triage", completed(Map.of("relevant", true))));
        commit(remote.repository(), StoreReferences.target(done), doneFiles, Objects.requireNonNull(main));
        try (var fixture = open(remote)) {

            var forged = store(fixture, open, new GitTreeEdit.Put(directory(open) + "parts/triage.yaml",
                    part("triage", completed(Map.of("relevant", true)))));
            var removed = store(fixture, done, new GitTreeEdit.Put(directory(done) + "parts/triage.yaml",
                    part("triage", Map.of("relevant", true))));

            assertAll(
                    () -> assertEquals(new Result.Refused(new ValidationResult.Invalid(List.of(
                                    new Violation("/triage/gdr/completion", StageChecks.COMPLETION_ONLY)))), forged,
                            "a completion added by an ordinary save"),
                    () -> assertEquals(new Result.Refused(new ValidationResult.Invalid(List.of(
                                    new Violation("/triage", StageChecks.READ_ONLY),
                                    new Violation("/triage/gdr/completion", StageChecks.COMPLETION_ONLY)))), removed,
                            "a completion removed by an ordinary save"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a concurrent save between two attempts is re-checked on the new tip")
    void concurrentSaveRecheckedOnNewTip(@Remote LocalRemote remote) {
        var key = document();
        var target = StoreReferences.target(key);
        seed(remote, key, completed(Map.of("relevant", true)), Map.of("finding", "x"), null);
        var operations = new ScriptedOperations().beforePush(target, () -> reopenOnRemote(remote, key));
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition(false),
                     new TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY, operations)) {
            value(fixture.writer().fetch());

            var result = complete(fixture, key, "assessment");

            assertAll(
                    () -> assertEquals(new Result.NotPerformed(FormsOutcome.STAGES_OPEN, "stages: open: triage"),
                            result, "the predecessor reopened by the rival is open on the new tip"),
                    () -> assertEquals(1, operations.pushes(target),
                            "the first attempt pushed and lost its lease, the second was refused by its step"),
                    () -> assertEquals(Map.of("finding", "x"), partOnRemote(remote, key, "assessment"),
                            "nothing completed"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a complete refused with STAGES_OPEN leaves the draft so the next operations succeed")
    void refusedOperationLeavesDraftForNextOperations(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, Map.of("relevant", true), Map.of("finding", "x"), null);
        try (var fixture = open(remote)) {

            var refused = complete(fixture, key, "assessment");
            var triage = complete(fixture, key, "triage");
            var assessment = complete(fixture, key, "assessment");

            assertAll(
                    () -> assertEquals(new Result.NotPerformed(FormsOutcome.STAGES_OPEN, "stages: open: triage"),
                            refused, "the open predecessor named"),
                    () -> performed(triage),
                    () -> performed(assessment),
                    () -> assertTrue(hasCompletion(partOnRemote(remote, key, "triage")),
                            "triage completed"),
                    () -> assertEquals("x", partOnRemote(remote, key, "assessment").get("finding"),
                            "the part of the tip kept"),
                    () -> assertTrue(hasCompletion(partOnRemote(remote, key, "assessment")),
                            "assessment completed after the refused attempt"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5, GDR-FORMS-2: a complete refused for a missing mandatory field leaves no completion in the draft")
    void refusedForMissingFieldLeavesNoCompletionInDraft(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, completed(Map.of("relevant", true)), Map.of(), Map.of());
        try (var fixture = open(remote)) {

            var refused = complete(fixture, key, "assessment");
            var inDraft = partInDraft(fixture, key, "assessment");
            var saved = store(fixture, key, new GitTreeEdit.Put(directory(key) + "parts/assessment.yaml",
                    part("assessment", Map.of("finding", "x"))));

            assertAll(
                    () -> assertEquals(new Result.Refused(new ValidationResult.MandatoryFieldsMissing(
                            List.of("/assessment/finding"))), refused, "the missing field of the part"),
                    () -> assertEquals(Map.of(), inDraft, "the draft holds the part of the tip, no completion"),
                    () -> performed(saved),
                    () -> assertEquals(Map.of("finding", "x"), partOnRemote(remote, key, "assessment"),
                            "the ordinary save of the part, without completion"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a repeated complete of a completed stage leaves its completion in the draft untouched")
    void repeatedCompleteLeavesCompletionUntouched(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, completed(Map.of("relevant", true)), Map.of("finding", "x"), null);
        try (var fixture = open(remote)) {

            var refused = complete(fixture, key, "triage");
            var inDraft = partInDraft(fixture, key, "triage");
            var saved = store(fixture, key, new GitTreeEdit.Put(directory(key) + "parts/assessment.yaml",
                    part("assessment", Map.of("finding", "y"))));

            assertAll(
                    () -> assertEquals(new Result.NotPerformed(FormsOutcome.TRANSITION_REFUSED,
                            "stage: already completed"), refused, "its part holds completion"),
                    () -> assertEquals(Map.of("at", "2026-12-01T09:00:00Z", "by", OTHER),
                            completionOf(inDraft), "the completion of the tip, at and by untouched"),
                    () -> performed(saved),
                    () -> assertEquals(Map.of("finding", "y"), partOnRemote(remote, key, "assessment"),
                            "the ordinary save of another part"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: complete of a part the draft holds undecodable is MALFORMED, nothing written")
    void undecodablePartInDraftIsMalformed(@Remote LocalRemote remote) {
        var key = document();
        var seeded = seed(remote, key, Map.of("relevant", true), null, null);
        var partPath = directory(key) + "parts/triage.yaml";
        try (var fixture = open(remote)) {
            performed(edit(fixture, key, new GitTreeEdit.Put(partPath, bytes(UNDECODABLE))));

            var result = complete(fixture, key, "triage");

            assertAll(
                    () -> assertEquals(new Result.NotPerformed(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                                    partPath + ": line 2, column 1: not well-formed YAML"), result,
                            "the part of the draft cannot be decoded, the detail naming the part file"),
                    () -> assertEquals(UNDECODABLE, draftFile(fixture, key, partPath), "the draft unchanged"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: complete on a tip with an undecodable part is MALFORMED and leaves no completion in the draft")
    void undecodablePartOnTipIsMalformed(@Remote LocalRemote remote) {
        var key = document();
        var main = seedMain(remote);
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.putAll(DocumentTransitionsTest.stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "A title",
                "owner", "draft"));
        files.put(directory(key) + NOTES, bytes("Notes.\n"));
        files.put(directory(key) + "parts/triage.yaml", part("triage", Map.of("relevant", true)));
        files.put(directory(key) + "parts/assessment.yaml", bytes(UNDECODABLE));
        var seeded = commit(remote.repository(), StoreReferences.target(key), files, main);
        try (var fixture = open(remote)) {

            var result = complete(fixture, key, "triage");

            assertAll(
                    () -> assertInstanceOf(Result.NotPerformed.class, result, "not performed"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), result.outcome(),
                            "the tip read fails on the part"),
                    () -> assertEquals(Map.of("relevant", true), partInDraft(fixture, key, "triage"),
                            "no staged completion left in the draft"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a refused complete restores the earlier edits of a draft that existed before the call")
    void refusedOperationRestoresEarlierDraftEdits(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, Map.of("relevant", true), Map.of("finding", "x"), null);
        try (var fixture = open(remote)) {
            performed(edit(fixture, key, new GitTreeEdit.Put(directory(key) + "parts/assessment.yaml",
                    part("assessment", Map.of("finding", "early")))));

            var refused = complete(fixture, key, "assessment");

            assertAll(
                    () -> assertEquals(new Result.NotPerformed(FormsOutcome.STAGES_OPEN, "stages: open: triage"),
                            refused, "the open predecessor named"),
                    () -> assertEquals(Map.of("finding", "early"), partInDraft(fixture, key, "assessment"),
                            "the earlier edit of the draft restored, neither the part of the tip nor a completion"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5, GDR-STORE-19: a restore never redirects into the draft of another pseudonym")
    void restoreSkippedWhenTheIdentityChanged(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, Map.of("relevant", true), Map.of("finding", "x"), null);
        var caller = TestPersons.caller("p-restoring");
        var other = "p-bound-after-save";
        try (var fixture = open(remote)) {
            // the lookups of the operation are the resolution, the staging draft and the save; the fourth, of the
            // restore, finds the pair bound to another pseudonym
            TestPersons.switchAfter(caller, 3, other);

            var refused = fixture.transitions().complete(caller, ATTESTATION, key, "assessment", change(List.of()));

            var staged = files(fixture.bareClone(), value(StoreReferences.draft("p-restoring", key)))
                    .get(directory(key) + "parts/assessment.yaml");
            assertNotNull(staged, "the draft of the call still holds what it staged");
            var stagedPart = value(new YamlDocumentCodec(schema()).part("assessment").decode(bytes(staged)));
            assertAll(
                    () -> assertEquals(new Result.NotPerformed(FormsOutcome.STAGES_OPEN, "stages: open: triage"),
                            refused, "the open predecessor named"),
                    () -> assertTrue(hasCompletion(stagedPart),
                            "the staged completion is still in the draft: a restore that ran removes it, so only"
                                    + " a restore skipped by the identity change, the fourth lookup, leaves it"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft(other, key))),
                            "nothing was written into a draft of the pseudonym the directory answers now"));
            // a skipped restore logs no warning
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "Did not fully restore");
        } finally {
            TestPersons.forget(caller);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a complete whose save throws restores the draft and propagates the exception unchanged")
    void throwingSaveRestoresDraft(@Remote LocalRemote remote) {
        var key = document();
        var seeded = seed(remote, key, Map.of("relevant", true), null, null);
        var failure = new IllegalStateException("signing source down");
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition(false),
                     new DocumentTransitionsTest.ThrowingSigning(failure))) {
            value(fixture.writer().fetch());
            performed(edit(fixture, key, new GitTreeEdit.Put(directory(key) + "parts/triage.yaml",
                    part("triage", Map.of("relevant", false)))));

            var thrown = assertThrows(IllegalStateException.class, () -> complete(fixture, key, "triage"));

            assertAll(
                    () -> assertSame(failure, thrown, "the exception of the save, not replaced"),
                    () -> assertEquals(0, thrown.getSuppressed().length, "the restore succeeded"),
                    () -> assertEquals(Map.of("relevant", false), partInDraft(fixture, key, "triage"),
                            "the earlier edit of the draft restored, no completion left in it"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a reopen whose save throws leaves a draft the call created without a change")
    void throwingReopenLeavesNoDraftChange(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, completed(Map.of("relevant", true)), null, null);
        var failure = new IllegalStateException("signing source down");
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition(false),
                     new DocumentTransitionsTest.ThrowingSigning(failure))) {
            value(fixture.writer().fetch());

            var thrown = assertThrows(IllegalStateException.class, () -> reopen(fixture, key, "triage"));

            assertAll(
                    () -> assertSame(failure, thrown, "the exception of the save, not replaced"),
                    () -> assertEquals(partOnRemote(remote, key, "triage"), partInDraft(fixture, key, "triage"),
                            "the part of the tip, its completion kept, not the part the reopen staged"));
        }
    }

    /**
     * Puts a reference in the place of the directory of the applied-draft references, so none of them can be written.
     * It is a reference and no other file: the listing of the references ends at a file below {@code refs/} that is
     * none.
     */
    private static void lockAppliedDrafts(Repository clone) {
        try {
            ObjectId tip = clone.getRefDatabase().getRefsByPrefix("refs/heads/").getFirst().getObjectId();
            Files.writeString(clone.getDirectory().toPath().resolve("refs/applied"), tip.name() + "\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @ParameterizedTest(name = "the author wrote the draft meanwhile: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-FORMS-5, GDR-STORE-3: a complete published without an acknowledgment is not reverted by the next save")
    void unacknowledgedCompleteIsNotReverted(boolean written, @Remote LocalRemote remote) {
        var key = document();
        var target = StoreReferences.target(key);
        var notes = directory(key) + NOTES;
        var autosaved = directory(key) + "autosaved.txt";
        seed(remote, key, Map.of("relevant", true), null, null);
        AtomicReference<@Nullable Fixture> opened = new AtomicReference<>();
        var operations = new ScriptedOperations().loseAcknowledgment(target);
        if (written) {
            operations.beforePush(target, () -> value(Objects.requireNonNull(opened.get()).writer().draft(AUTHOR, key,
                    List.of(new GitTreeEdit.Put(autosaved, bytes("autosave\n"))), "Autosave")));
        }
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition(false),
                     new TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY, operations)) {
            opened.set(fixture);
            value(fixture.writer().fetch());

            var unseen = complete(fixture, key, "triage");
            var stagedLeft = hasCompletion(partInDraft(fixture, key, "triage"));
            performed(store(fixture, key, new GitTreeEdit.Put(notes, bytes("Later.\n"))));

            var published = files(remote.repository(), target);
            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.UNREACHABLE)),
                            unseen.outcome(), "the operation does not know whether it was published"),
                    () -> assertEquals(written, stagedLeft,
                            "the draft is restored unless the author wrote it meanwhile"),
                    () -> assertTrue(hasCompletion(partOnRemote(remote, key, "triage")), "the completion stays"),
                    () -> assertEquals("Later.\n", published.get(notes), "with the later edit"),
                    () -> assertEquals(written ? "autosave\n" : null, published.get(autosaved),
                            "and the autosave"));
        }
    }

    /** What a complete whose push is published without an acknowledgment, and the save after it, left behind. */
    private record Unacknowledged(Result unseen, Map<String, String> afterComplete, Map<String, String> published) {
    }

    /**
     * Completes triage for a caller of its own over a remote that publishes the push and loses its answer, runs an
     * action before one lookup of that caller, and then saves a later edit.
     *
     * @param lookups the lookups of the caller answered before the action runs: 2 are the call and its draft write, so
     *                the action runs before the save reads the draft; 3 add the save, so it runs before the restore
     *                writes
     * @param action  the action, given the fixture, the caller and the key
     */
    private Unacknowledged unacknowledged(LocalRemote remote, int lookups, RestoreAction action) {
        var key = document();
        var target = StoreReferences.target(key);
        seed(remote, key, Map.of("relevant", true), null, null);
        var caller = TestPersons.caller("p-restoring");
        var operations = new ScriptedOperations().loseAcknowledgment(target);
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition(false),
                     new TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY, operations)) {
            value(fixture.writer().fetch());
            TestPersons.beforeLookup(caller, lookups, () -> action.run(fixture, caller, key));

            var unseen = fixture.transitions().complete(caller, ATTESTATION, key, "triage", change(List.of()));
            var afterComplete = files(remote.repository(), target);
            unlockRecords(fixture.bareClone());
            var later = fixture.perform(caller, ATTESTATION, key, "store",
                    List.of(new GitTreeEdit.Put(directory(key) + NOTES, bytes("Later.\n"))));
            assertInstanceOf(Result.Performed.class, later, () -> "the later save is performed: " + later);

            return new Unacknowledged(unseen, afterComplete, files(remote.repository(), target));
        } finally {
            TestPersons.forget(caller);
        }
    }

    /** What a test lets happen between two steps of a stage operation. */
    private interface RestoreAction {

        void run(Fixture fixture, Caller caller, DocumentKey key);
    }

    private static void autosave(Fixture fixture, Caller caller, DocumentKey key) {
        value(fixture.writer().draft(caller, key,
                List.of(new GitTreeEdit.Put(directory(key) + "autosaved.txt", bytes("autosave\n"))), "Autosave"));
    }

    /** Takes the lock file of every record a save wrote before its push, so that none of them can be written. */
    private static List<String> lockRecords(Fixture fixture) {
        try {
            List<String> locked = new ArrayList<>();
            for (var ref : fixture.bareClone().getRefDatabase().getRefsByPrefix("refs/applying/")) {
                lock(fixture.bareClone(), ref.getName());
                locked.add(ref.getName());
            }
            return locked;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Releases the lock files of {@link #lockRecords}. */
    private static void unlockRecords(Repository clone) {
        Path records = clone.getDirectory().toPath().resolve("refs/applying");
        if (!Files.isDirectory(records)) {
            return;
        }
        try (var files = Files.walk(records)) {
            for (Path lock : files.filter(file -> file.toString().endsWith(".lock")).toList()) {
                Files.delete(lock);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean triageCompleted(Map<String, String> files) {
        String part = files.entrySet().stream().filter(file -> file.getKey().endsWith("parts/triage.yaml"))
                .map(Map.Entry::getValue).findFirst().orElse("");
        return hasCompletion(value(new YamlDocumentCodec(schema()).part("triage").decode(bytes(part))));
    }

    private static @Nullable String file(Map<String, String> files, String name) {
        return files.entrySet().stream().filter(file -> file.getKey().endsWith(name)).map(Map.Entry::getValue)
                .findFirst().orElse(null);
    }

    @Test
    @DisplayName("GDR-FORMS-5, GDR-STORE-3: an autosave before the save read the draft does not let the next save take"
            + " back a complete published without an acknowledgment")
    void autosaveBeforeTheSaveReadKeepsThePublishedComplete(@Remote LocalRemote remote) {
        var ran = unacknowledged(remote, 2, StageOperationsTest::autosave);

        assertAll(
                () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.UNREACHABLE)),
                        ran.unseen().outcome(), "the operation does not know whether it was published"),
                () -> assertEquals("autosave\n", file(ran.afterComplete(), "autosaved.txt"),
                        "the save applied the autosave with the completion"),
                () -> assertTrue(triageCompleted(ran.afterComplete()), "the completion is published"),
                () -> assertTrue(triageCompleted(ran.published()), "the next save keeps the completion"),
                () -> assertEquals("Later.\n", file(ran.published(), NOTES), "with the later edit"),
                () -> assertEquals("autosave\n", file(ran.published(), "autosaved.txt"), "and the autosave"));
    }

    @Test
    @DisplayName("GDR-FORMS-5, GDR-STORE-3: an autosave that lands before the restoring write is published by the next"
            + " save")
    void autosaveBeforeTheRestoringWriteIsPublishedLater(@Remote LocalRemote remote) {
        var ran = unacknowledged(remote, 3, StageOperationsTest::autosave);

        assertAll(
                () -> assertNull(file(ran.afterComplete(), "autosaved.txt"), "the save did not apply the autosave"),
                () -> assertTrue(triageCompleted(ran.afterComplete()), "the completion is published"),
                () -> assertTrue(triageCompleted(ran.published()), "the next save keeps the completion"),
                () -> assertEquals("Later.\n", file(ran.published(), NOTES), "with the later edit"),
                () -> assertEquals("autosave\n", file(ran.published(), "autosaved.txt"),
                        "and the autosave, which no restore counted as applied"));
    }

    @Test
    @DisplayName("GDR-FORMS-5, GDR-STORE-3: a restore whose record cannot be written reverts nothing that was published")
    void restoreWithoutItsRecordRevertsNothing(@Remote LocalRemote remote) {
        List<String> locked = new ArrayList<>();
        var ran = unacknowledged(remote, 3, (fixture, caller, key) -> locked.addAll(lockRecords(fixture)));

        assertAll(
                () -> assertEquals(1, locked.size(), "the record of the save was held when the restore ran"),
                () -> assertTrue(triageCompleted(ran.afterComplete()), "the completion is published"),
                () -> assertTrue(triageCompleted(ran.published()), "the next save keeps the completion"),
                () -> assertEquals("Later.\n", file(ran.published(), NOTES), "with the later edit"));
    }

    @ParameterizedTest(name = "the applied-draft reference can be written: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("GDR-FORMS-5: a complete whose listener throws after the push leaves the staged completion in the kept draft")
    void listenerThrowingAfterPushKeepsAppliedDraft(boolean writable, @Remote LocalRemote remote) {
        var key = document();
        var target = StoreReferences.target(key);
        var autosaved = directory(key) + "autosaved.txt";
        seed(remote, key, Map.of("relevant", true), null, null);
        var failure = new IllegalStateException("listener down");
        AtomicReference<@Nullable Fixture> opened = new AtomicReference<>();
        var operations = new ScriptedOperations().beforePush(target, () -> {
            var writer = Objects.requireNonNull(opened.get()).writer();
            value(writer.draft(AUTHOR, key, List.of(new GitTreeEdit.Put(autosaved, bytes("autosave\n"))),
                    "Autosave"));
            if (!writable) {
                lockAppliedDrafts(writer.repository());
            }
        });
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition(false),
                     new TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY, operations)) {
            opened.set(fixture);
            value(fixture.writer().fetch());
            try (var subscription = fixture.writer().subscribe(target, (branch, commitId) -> {
                     throw failure;
                 })) {

                var thrown = assertThrows(IllegalStateException.class, () -> complete(fixture, key, "triage"));

                assertAll(
                        () -> assertSame(failure, thrown, "the exception of the listener, not replaced"),
                        () -> assertEquals(0, thrown.getSuppressed().length, "no restore failed"),
                        () -> assertTrue(hasCompletion(partOnRemote(remote, key, "triage")),
                                "the pushed commit carries the completion"),
                        () -> assertTrue(hasCompletion(partInDraft(fixture, key, "triage")),
                                "the draft the save kept still holds the staged completion, not restored"),
                        () -> assertEquals("autosave\n", draftFile(fixture, key, autosaved),
                                "the draft kept with the autosave of the author"));
            }
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a draft written again from the pushed commit before a listener throws is not restored")
    void listenerThrowingAfterRecreatingDraftKeepsIt(@Remote LocalRemote remote) {
        var key = document();
        var target = StoreReferences.target(key);
        var autosaved = directory(key) + "autosaved.txt";
        seed(remote, key, Map.of("relevant", true), null, null);
        var failure = new IllegalStateException("listener down");
        AtomicReference<@Nullable String> recreated = new AtomicReference<>();
        try (var fixture = open(remote)) {
            try (var subscription = fixture.writer().subscribe(target, (branch, commitId) -> {
                     recreated.set(value(fixture.writer().draft(AUTHOR, key,
                             List.of(new GitTreeEdit.Put(autosaved, bytes("autosave\n"))), "Autosave")));
                     throw failure;
                 })) {

                var thrown = assertThrows(IllegalStateException.class, () -> complete(fixture, key, "triage"));

                assertAll(
                        () -> assertSame(failure, thrown, "the exception of the listener, not replaced"),
                        () -> assertEquals(0, thrown.getSuppressed().length, "no restore failed"),
                        () -> assertTrue(hasCompletion(partOnRemote(remote, key, "triage")),
                                "the pushed commit carries the completion"),
                        () -> assertTrue(hasCompletion(partInDraft(fixture, key, "triage")),
                                "the draft written again from the pushed commit keeps the completion"),
                        () -> assertEquals("autosave\n", draftFile(fixture, key, autosaved),
                                "the draft as the listener wrote it"),
                        () -> assertEquals(ObjectId.fromString(Objects.requireNonNull(recreated.get())),
                                tip(fixture.bareClone(), value(StoreReferences.draft(TestPersons.pseudonymOf(AUTHOR), key))),
                                "no restore commit on top of the draft the listener wrote"));
            }
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a draft write of the author during the save of a refused complete is not overwritten")
    void laterDraftWriteIsNotOverwritten(@Remote LocalRemote remote) {
        var key = document();
        var target = StoreReferences.target(key);
        var partPath = directory(key) + "parts/assessment.yaml";
        var newer = part("assessment", Map.of("finding", "newer"));
        seed(remote, key, completed(Map.of("relevant", true)), Map.of("finding", "x"), null);
        AtomicReference<@Nullable Fixture> opened = new AtomicReference<>();
        var operations = new ScriptedOperations().beforePush(target, () -> {
            reopenOnRemote(remote, key);
            value(Objects.requireNonNull(opened.get()).writer().draft(AUTHOR, key,
                    List.of(new GitTreeEdit.Put(partPath, newer)), "Autosave"));
        });
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition(false),
                     new TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY, operations)) {
            opened.set(fixture);
            value(fixture.writer().fetch());

            var result = complete(fixture, key, "assessment");

            assertAll(
                    () -> assertEquals(new Result.NotPerformed(FormsOutcome.STAGES_OPEN, "stages: open: triage"),
                            result, "the predecessor reopened by the rival is open on the new tip"),
                    () -> assertEquals(Map.of("finding", "newer"), partInDraft(fixture, key, "assessment"),
                            "the later draft write of the author kept, not the content before the call"),
                    () -> assertEquals(Map.of("finding", "x"), partOnRemote(remote, key, "assessment"),
                            "nothing completed"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5, GDR-NFR-3: an incomplete restore logs GIT_FORMS-100 with the mechanism and the restoration only")
    void incompleteRestoreIsLogged(@Remote LocalRemote remote) {
        var key = document();
        var target = StoreReferences.target(key);
        var partPath = directory(key) + "parts/assessment.yaml";
        seed(remote, key, completed(Map.of("relevant", true)), Map.of("finding", "x"), null);
        AtomicReference<@Nullable Fixture> opened = new AtomicReference<>();
        var operations = new ScriptedOperations().beforePush(target, () -> {
            reopenOnRemote(remote, key);
            value(Objects.requireNonNull(opened.get()).writer().draft(AUTHOR, key,
                    List.of(new GitTreeEdit.Put(partPath, part("assessment", Map.of("finding", "newer")))),
                    "Autosave"));
        });
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition(false),
                     new TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY, operations)) {
            opened.set(fixture);
            value(fixture.writer().fetch());

            var result = complete(fixture, key, "assessment");

            assertEquals(FormsOutcome.STAGES_OPEN, result.outcome(), "the operation is not performed");
            // the document file is restored, the part the autosave changed is not: PARTLY_RESTORED
            LogAsserts.assertSingleLogMessagePresent(TestLogLevel.WARN,
                    GitFormsLogMessages.WARN.RESTORE_INCOMPLETE.format(Mechanism.SAVE.fileName(),
                            DraftStaging.Restoration.PARTLY_RESTORED.name()));
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, directory(key));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a restore whose draft write fails logs GIT_FORMS-100 with FAILED and leaves the draft")
    void failedRestoreIsLogged(@Remote LocalRemote remote) {
        var key = document();
        var target = StoreReferences.target(key);
        var draft = value(StoreReferences.draft(TestPersons.pseudonymOf(AUTHOR), key));
        seed(remote, key, completed(Map.of("relevant", true)), Map.of("finding", "x"), null);
        AtomicReference<@Nullable Fixture> opened = new AtomicReference<>();
        var operations = new ScriptedOperations().beforePush(target, () -> {
            reopenOnRemote(remote, key);
            lock(Objects.requireNonNull(opened.get()).bareClone(), draft);
        });
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition(false),
                     new TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY, operations)) {
            opened.set(fixture);
            value(fixture.writer().fetch());

            var result = complete(fixture, key, "assessment");

            var staged = files(fixture.bareClone(), draft).get(directory(key) + "parts/assessment.yaml");
            assertNotNull(staged, "the draft holds the part");
            assertAll(
                    () -> assertEquals(FormsOutcome.STAGES_OPEN, result.outcome(),
                            "the result is the one of the operation"),
                    () -> assertTrue(hasCompletion(value(new YamlDocumentCodec(schema()).part("assessment")
                            .decode(bytes(staged)))), "the staged completion is left in the draft"));
            LogAsserts.assertSingleLogMessagePresent(TestLogLevel.WARN,
                    GitFormsLogMessages.WARN.RESTORE_INCOMPLETE.format(Mechanism.SAVE.fileName(),
                            DraftStaging.Restoration.FAILED.name()));
        }
    }

    /** Takes the lock file of a reference, so that no write of it succeeds. */
    private static void lock(Repository repository, String ref) {
        try {
            Files.createFile(repository.getDirectory().toPath().resolve(ref + ".lock"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-7: a malformed attestation refuses complete and reopen before anything is written")
    void malformedAttestationRefusesStageOperations(@Remote LocalRemote remote) {
        var key = document();
        var seeded = seed(remote, key, completed(Map.of("relevant", true)), null, null);
        IdentityVerifier neverCalled = mock(IdentityVerifier.class);
        replay(neverCalled);
        Attestation withoutTrailers = () -> null;
        // complete and reopen of triage both require verification, so each call would reach the verifier if the
        // attestation were checked after it
        var verifiedTriage = definition(TestWorkflow.of(TRANSITIONS, """
                stages:
                  - { name: triage, part: triage, complete: { step-up: true }, reopen: { step-up: true } }
                  - name: assessment
                    part: assessment
                    after: [triage]
                    when: { field: /triage/relevant, equals: true }
                    narrative: [assessment-notes]
                  - { name: response, part: response, after: [assessment] }
                """));
        try (var fixture = DocumentTransitionsTest.open(temp, remote, verifiedTriage,
                     new TestSigning(Integer.MAX_VALUE), neverCalled)) {
            value(fixture.writer().fetch());

            var completed = fixture.transitions().complete(AUTHOR, withoutTrailers, key, "triage",
                    change(List.of()));
            var reopened = fixture.transitions().reopen(AUTHOR, withoutTrailers, key, "triage", change(List.of()));

            var refused = new Result.NotPerformed(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                    "attestation: no trailers");
            assertAll(
                    () -> assertEquals(refused, completed, "complete"),
                    () -> assertEquals(refused, reopened, "reopen"),
                    () -> verify(neverCalled),
                    () -> assertNull(tip(fixture.bareClone(),
                            value(StoreReferences.draft(TestPersons.pseudonymOf(AUTHOR), key))), "no draft"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: an autosave between the read of the staged part and the draft write survives the restore")
    void autosaveBeforeStagingWriteSurvivesRestore(@Remote LocalRemote remote) {
        var key = document();
        var partPath = directory(key) + "parts/assessment.yaml";
        seed(remote, key, Map.of("relevant", true), Map.of("finding", "x"), null);
        var caller = TestPersons.caller("p-autosaving");
        try (var fixture = open(remote)) {
            performed(fixture.perform(caller, ATTESTATION, key, "edit", List.of(new GitTreeEdit.Put(partPath,
                    part("assessment", Map.of("finding", "early"))))));
            // the lookups of the operation are the resolution and the staging draft write: before the second, after
            // the staged part was read, the author's autosave lands
            TestPersons.beforeLookup(caller, 1, () -> value(fixture.writer().draft(caller, key,
                    List.of(new GitTreeEdit.Put(partPath, part("assessment", Map.of("finding", "autosaved")))),
                    "Autosave")));

            var refused = fixture.transitions().complete(caller, ATTESTATION, key, "assessment", change(List.of()));

            var restored = files(fixture.bareClone(), value(StoreReferences.draft("p-autosaving", key)))
                    .get(partPath);
            assertNotNull(restored, "the draft holds the part");
            assertAll(
                    () -> assertEquals(new Result.Conflicting(List.of(partPath)), refused,
                            "the write overtook the autosave"),
                    () -> assertEquals(Map.of("finding", "autosaved"),
                            value(new YamlDocumentCodec(schema()).part("assessment").decode(bytes(restored))),
                            "the autosave restored, neither the content read before it nor a completion"));
            // a complete restore logs no warning
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "Did not fully restore");
        } finally {
            TestPersons.forget(caller);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: an autosave between the read and the write of a performable operation is not overwritten")
    void autosaveBeforeStagingWriteIsKept(@Remote LocalRemote remote) {
        var key = document();
        var partPath = directory(key) + "parts/triage.yaml";
        var seeded = seed(remote, key, Map.of("relevant", true), null, null);
        var caller = TestPersons.caller("p-overtaken");
        try (var fixture = open(remote)) {
            // before the staging draft write, after the part was read
            TestPersons.beforeLookup(caller, 1, () -> value(fixture.writer().draft(caller, key,
                    List.of(new GitTreeEdit.Put(partPath, part("triage", Map.of("relevant", false)))), "Autosave")));

            var result = fixture.transitions().complete(caller, ATTESTATION, key, "triage", change(List.of()));

            var kept = files(fixture.bareClone(), value(StoreReferences.draft("p-overtaken", key))).get(partPath);
            assertNotNull(kept, "the draft holds the part");
            assertAll(
                    () -> assertEquals(new Result.Conflicting(List.of(partPath)), result, "nothing completed"),
                    () -> assertEquals(Map.of("relevant", false),
                            value(new YamlDocumentCodec(schema()).part("triage").decode(bytes(kept))),
                            "the autosave kept"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)), "nothing saved"));
        } finally {
            TestPersons.forget(caller);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: an autosave that changes the mode of the part alone is not overwritten")
    void autosavedModeBeforeStagingWriteIsKept(@Remote LocalRemote remote) {
        var key = document();
        var partPath = directory(key) + "parts/assessment.yaml";
        var content = part("assessment", Map.of("finding", "early"));
        var seeded = seed(remote, key, Map.of("relevant", true), Map.of("finding", "x"), null);
        var caller = TestPersons.caller("p-mode");
        try (var fixture = open(remote)) {
            performed(fixture.perform(caller, ATTESTATION, key, "edit", List.of(new GitTreeEdit.Put(partPath,
                    content, GitTreeEdit.Mode.EXECUTABLE_FILE))));
            TestPersons.beforeLookup(caller, 1, () -> value(fixture.writer().draft(caller, key,
                    List.of(new GitTreeEdit.Put(partPath, content)), "Autosave")));

            var result = fixture.transitions().complete(caller, ATTESTATION, key, "assessment", change(List.of()));

            assertAll(
                    () -> assertEquals(new Result.Conflicting(List.of(partPath)), result, "nothing completed"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)), "nothing saved"));
        } finally {
            TestPersons.forget(caller);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: an autosave of the document file that lands during a transition is saved with it")
    void autosaveDuringTransitionIsSaved(@Remote LocalRemote remote) {
        var key = document();
        var documentPath = directory(key) + DocumentLayout.DOCUMENT_FILE;
        seed(remote, key, Map.of("relevant", true), null, null);
        var caller = TestPersons.caller("p-transitioning");
        var autosaved = DocumentTransitionsTest.data("Autosaved", "owner");
        try (var fixture = open(remote)) {
            // after the call found no draft, before its save: the transition writes nothing into a draft, so the
            // autosave meets no write of the call and is saved as a draft that was there from the start
            TestPersons.beforeLookup(caller, 1, () -> value(fixture.writer().draft(caller, key,
                    List.of(new GitTreeEdit.Put(documentPath, autosaved)), "Autosave")));

            var result = fixture.perform(caller, ATTESTATION, key, "store", List.of());

            var saved = files(remote.repository(), StoreReferences.target(key)).get(documentPath);
            assertAll(
                    () -> performed(result),
                    () -> assertNotNull(saved, "the file of the document"),
                    () -> assertEquals("Autosaved",
                            value(new YamlDocumentCodec(schema()).decode(bytes(saved))).get("title"),
                            "the autosave saved"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-transitioning", key))),
                            "no draft left"));
        } finally {
            TestPersons.forget(caller);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a complete that ends as Conflicting leaves no completion in the draft")
    void conflictingOperationLeavesNoCompletionInDraft(@Remote LocalRemote remote) {
        var key = document();
        var partPath = directory(key) + "parts/triage.yaml";
        var seeded = seed(remote, key, Map.of("relevant", true), null, null);
        try (var fixture = open(remote)) {

            var result = fixture.transitions().complete(AUTHOR, ATTESTATION, key, "triage",
                    new DocumentTransitions.Change(List.of(), Map.of(partPath, OTHER_BLOB), "Stage operation"));

            assertAll(
                    () -> assertEquals(new Result.Conflicting(List.of(partPath)), result,
                            "the part differs on the tip from the blob the caller loaded"),
                    () -> assertEquals(Map.of("relevant", true), partInDraft(fixture, key, "triage"),
                            "the draft holds the part of the tip, no completion"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a refused complete puts a path back with the mode the draft held, executable or symbolic link")
    void refusedOperationKeepsModeOfRestoredPath(@Remote LocalRemote remote) {
        var key = document();
        var tool = directory(key) + "tool.sh";
        var link = directory(key) + "latest";
        var executable = new GitTreeEdit.Put(tool, bytes("#!/bin/sh\n"), GitTreeEdit.Mode.EXECUTABLE_FILE);
        var symlink = new GitTreeEdit.Put(link, bytes("narrative"), GitTreeEdit.Mode.SYMLINK);
        seed(remote, key, Map.of("relevant", true), Map.of("finding", "x"), null);
        try (var fixture = open(remote)) {
            value(fixture.writer().draft(AUTHOR, key, List.of(executable, symlink), "Autosave"));

            var refused = fixture.transitions().complete(AUTHOR, ATTESTATION, key, "assessment",
                    change(List.of(new GitTreeEdit.Put(tool, bytes("changed\n")),
                            new GitTreeEdit.Put(link, bytes("x")))));

            assertAll(
                    () -> assertEquals(new Result.NotPerformed(FormsOutcome.STAGES_OPEN, "stages: open: triage"),
                            refused, "the open predecessor named"),
                    () -> assertEquals(Optional.of(executable), draftPut(fixture, key, tool),
                            "the executable file put back with its content and its mode"),
                    () -> assertEquals(Optional.of(symlink), draftPut(fixture, key, link),
                            "the symbolic link put back with its target and its mode"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a later draft write that changes only the mode of a staged path is not overwritten")
    void laterModeChangeIsNotOverwritten(@Remote LocalRemote remote) {
        var key = document();
        var target = StoreReferences.target(key);
        var tool = directory(key) + "tool.sh";
        var later = new GitTreeEdit.Put(tool, bytes("staged\n"), GitTreeEdit.Mode.EXECUTABLE_FILE);
        seed(remote, key, completed(Map.of("relevant", true)), Map.of("finding", "x"), null);
        AtomicReference<@Nullable Fixture> opened = new AtomicReference<>();
        var operations = new ScriptedOperations().beforePush(target, () -> {
            reopenOnRemote(remote, key);
            value(Objects.requireNonNull(opened.get()).writer().draft(AUTHOR, key, List.of(later), "Autosave"));
        });
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition(false),
                     new TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY, operations)) {
            opened.set(fixture);
            value(fixture.writer().fetch());

            var result = fixture.transitions().complete(AUTHOR, ATTESTATION, key, "assessment",
                    change(List.of(new GitTreeEdit.Put(tool, bytes("staged\n")))));

            assertAll(
                    () -> assertEquals(new Result.NotPerformed(FormsOutcome.STAGES_OPEN, "stages: open: triage"),
                            result, "the predecessor reopened by the rival is open on the new tip"),
                    () -> assertEquals(Optional.of(later), draftPut(fixture, key, tool),
                            "the same content with the later mode kept, not deleted as the call staged it"),
                    () -> assertEquals(Map.of("finding", "x"), partInDraft(fixture, key, "assessment"),
                            "the staged part the later write left alone restored, no completion"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a refused complete deletes a path its edits added that neither the draft nor the branch held")
    void refusedOperationDeletesAddedPath(@Remote LocalRemote remote) {
        var key = document();
        var added = directory(key) + "added.txt";
        seed(remote, key, Map.of("relevant", true), Map.of("finding", "x"), null);
        try (var fixture = open(remote)) {

            var refused = fixture.transitions().complete(AUTHOR, ATTESTATION, key, "assessment",
                    change(List.of(new GitTreeEdit.Put(added, bytes("added\n")))));

            assertAll(
                    () -> assertEquals(new Result.NotPerformed(FormsOutcome.STAGES_OPEN, "stages: open: triage"),
                            refused, "the open predecessor named"),
                    () -> assertEquals(Optional.empty(), draftPut(fixture, key, added), "the added path deleted"),
                    () -> assertEquals(Map.of("finding", "x"), partInDraft(fixture, key, "assessment"),
                            "the part of the tip, no completion"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a refused complete whose every staged path a later draft write changed restores none")
    void laterWriteOfEveryPathSkipsRestore(@Remote LocalRemote remote) {
        var key = document();
        var target = StoreReferences.target(key);
        var added = directory(key) + "added.txt";
        var documentPath = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var laterDocument = DocumentTransitionsTest.data("A later title", "owner");
        seed(remote, key, completed(Map.of("relevant", true)), Map.of("finding", "x"), null);
        AtomicReference<@Nullable Fixture> opened = new AtomicReference<>();
        var operations = new ScriptedOperations().beforePush(target, () -> {
            reopenOnRemote(remote, key);
            value(Objects.requireNonNull(opened.get()).writer().draft(AUTHOR, key, List.of(
                            new GitTreeEdit.Put(directory(key) + "parts/assessment.yaml",
                                    part("assessment", Map.of("finding", "later"))),
                            new GitTreeEdit.Put(documentPath, laterDocument),
                            new GitTreeEdit.Put(added, bytes("later\n"))),
                    "Autosave"));
        });
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition(false),
                     new TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY, operations)) {
            opened.set(fixture);
            value(fixture.writer().fetch());

            var result = fixture.transitions().complete(AUTHOR, ATTESTATION, key, "assessment",
                    change(List.of(new GitTreeEdit.Put(added, bytes("added\n")))));

            assertAll(
                    () -> assertEquals(new Result.NotPerformed(FormsOutcome.STAGES_OPEN, "stages: open: triage"),
                            result, "the predecessor reopened by the rival is open on the new tip"),
                    () -> assertEquals(Map.of("finding", "later"), partInDraft(fixture, key, "assessment"),
                            "the later part kept"),
                    () -> assertEquals(Optional.of(new GitTreeEdit.Put(documentPath, laterDocument)),
                            draftPut(fixture, key, documentPath), "the later document file kept"),
                    () -> assertEquals(Optional.of(new GitTreeEdit.Put(added, bytes("later\n"))),
                            draftPut(fixture, key, added), "the later file kept"));
            // a skipped restore logs no warning
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "Did not fully restore");
        }
    }

    /** A file of the author's draft in the writer's clone with its mode, empty when the draft holds none. */
    private static Optional<GitTreeEdit.Put> draftPut(Fixture fixture, DocumentKey key, String path) {
        return new CloneReader(fixture.bareClone()).file(value(StoreReferences.draft(TestPersons.pseudonymOf(AUTHOR), key)),
                path);
    }

    /** A full blob id that no file of a fixture has. */
    private static final String OTHER_BLOB = "1111111111111111111111111111111111111111";

    /** A YAML text that cannot be parsed: an unclosed flow sequence. */
    private static final String UNDECODABLE = "relevant: [\n";

    /** A file of the author's draft in the writer's clone, {@code null} when the draft holds none. */
    private static @Nullable String draftFile(Fixture fixture, DocumentKey key, String path) {
        return files(fixture.bareClone(), value(StoreReferences.draft(TestPersons.pseudonymOf(AUTHOR), key))).get(path);
    }

    /** The part of a document in the author's draft in the writer's clone, empty when the draft holds none. */
    private static Map<String, @Nullable Object> partInDraft(Fixture fixture, DocumentKey key, String property) {
        @Nullable String content = draftFile(fixture, key, directory(key) + "parts/" + property + ".yaml");
        return content == null ? Map.of()
                : value(new YamlDocumentCodec(schema()).part(property).decode(bytes(content)));
    }

    /** A rival writer that removes the completion of triage on the remote, as its reopen would. */
    private static void reopenOnRemote(LocalRemote remote, DocumentKey key) {
        String target = StoreReferences.target(key);
        Map<String, byte[]> files = new LinkedHashMap<>();
        files(remote.repository(), target).forEach((path, content) -> files.put(path,
                content.getBytes(StandardCharsets.UTF_8)));
        files.put(directory(key) + "parts/triage.yaml", part("triage", Map.of("relevant", true)));
        commit(remote.repository(), target, files, Objects.requireNonNull(tip(remote.repository(), target)));
    }
}
