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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.state;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.StageOperationsTest.AUTHOR;
import static de.cuioss.git.document.forms.StageOperationsTest.completed;
import static de.cuioss.git.document.forms.StageOperationsTest.seed;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The stage gate of the transition out of the first state and of every finalize (GDR-FORMS-2, GDR-FORMS-5) against a
 * {@code git-testing} local remote: a stage that does not apply never blocks with its mandatory fields, an applicable
 * stage still open blocks with {@code STAGES_OPEN} naming it, on the leave of the first state and on every finalize, a
 * finalize from a later state, the verification of a save that ran no step and a resumed finalize included, with nothing
 * saved or finalized, a completed applicable stage whose part lacks a mandatory field still blocks with
 * {@code MANDATORY_FIELDS_MISSING}, and a workflow without stages checks {@code required} on the whole document.
 * <p>
 * The schema, the workflows, the outcomes and the details are literals, being the contract; the keys are generated
 * ULIDs.
 */
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("DocumentTransitions, the stage gate (GDR-FORMS-2, GDR-FORMS-5)")
class StageGateTest {

    /** The refusal of the gate while the stage {@code assessment} applies and is open. */
    private static final Result STAGES_OPEN = new Result.NotPerformed(FormsOutcome.STAGES_OPEN,
            "stages: open: assessment");

    /**
     * The transitions of {@link StageOperationsTest#TRANSITIONS} with a finalize of {@code approved} to
     * {@code approved}, whose draft changes nothing on a document already in {@code approved}.
     */
    private static final String REFINALIZE = StageOperationsTest.TRANSITIONS
            + "  - { name: refinalize, from: approved, to: approved, mechanism: finalize, verify-identity: false }\n";

    @TempDir
    Path temp;

    private Fixture open(LocalRemote remote, DocumentTransitions.Definition definition) {
        var fixture = DocumentTransitionsTest.open(temp, remote, definition, new TestSigning(Integer.MAX_VALUE));
        value(fixture.writer().fetch());
        return fixture;
    }

    private Fixture open(LocalRemote remote) {
        return open(remote, StageOperationsTest.definition(false));
    }

    private static Result perform(Fixture fixture, String transition, DocumentKey key) {
        return fixture.perform(AUTHOR, ATTESTATION, key, transition, List.of());
    }

    @Test
    @DisplayName("GDR-FORMS-2: a stage that does not apply with mandatory fields missing does not block a finalize")
    void notApplicableStageDoesNotBlockFinalize(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, "review", completed(Map.of("relevant", false)), Map.of(), completed(Map.of("answer", "y")));
        try (var fixture = open(remote)) {

            var result = perform(fixture, "approve", key);

            var finalized = assertInstanceOf(Result.Performed.class, result,
                    () -> "finalized: " + result.outcome() + " " + result.detail());
            assertAll(
                    () -> assertNotNull(finalized.version(), "a version"),
                    () -> assertEquals("approved", state(remote.repository(), StoreReferences.MAIN,
                            directory(key) + DocumentLayout.DOCUMENT_FILE), "finalized into main, /assessment/finding "
                            + "of the stage that does not apply dropped"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: an applicable stage still open blocks submission with STAGES_OPEN naming it")
    void openStageBlocksSubmission(@Remote LocalRemote remote) {
        var key = document();
        var seeded = seed(remote, key, completed(Map.of("relevant", true)), Map.of("finding", "x"),
                completed(Map.of("answer", "y")));
        try (var fixture = open(remote)) {

            var result = perform(fixture, "submit", key);

            assertAll(
                    () -> assertEquals(new Result.NotPerformed(FormsOutcome.STAGES_OPEN, "stages: open: assessment"),
                            result, "the open applicable stage named"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: every stage completed or not applicable lets the submission pass")
    void doneStagesLetSubmissionPass(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, completed(Map.of("relevant", false)), null, completed(Map.of("answer", "y")));
        try (var fixture = open(remote)) {

            var result = perform(fixture, "submit", key);

            assertAll(
                    () -> assertInstanceOf(Result.Performed.class, result,
                            () -> "submitted: " + result.outcome() + " " + result.detail()),
                    () -> assertEquals("review", state(remote.repository(), StoreReferences.target(key),
                            directory(key) + DocumentLayout.DOCUMENT_FILE), "in review"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-2: a completed applicable stage with a missing mandatory field still blocks")
    void completedStageWithMissingFieldBlocks(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, completed(Map.of("relevant", true)), completed(Map.of()), completed(Map.of("answer", "y")));
        try (var fixture = open(remote)) {

            var result = perform(fixture, "submit", key);

            assertEquals(new Result.Refused(new ValidationResult.MandatoryFieldsMissing(
                    List.of("/assessment/finding"))), result, "the missing field of the applicable stage");
        }
    }

    @Test
    @DisplayName("GDR-FORMS-2, GDR-FORMS-5: a finalize with an applicable stage still open is refused with STAGES_OPEN")
    void openStageBlocksFinalize(@Remote LocalRemote remote) {
        var key = document();
        var seeded = seed(remote, key, "review", completed(Map.of("relevant", true)), Map.of("finding", "x"),
                completed(Map.of("answer", "y")));
        try (var fixture = open(remote)) {
            var mainBefore = tip(remote.repository(), StoreReferences.MAIN);

            var result = perform(fixture, "approve", key);

            assertAll(
                    () -> assertEquals(STAGES_OPEN, result, "the open applicable stage named on a finalize that does "
                            + "not leave the first state"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"),
                    () -> assertNothingFinalized(remote, key, mainBefore));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-2, GDR-FORMS-5: the verification of a save that ran no step applies the gate")
    void openStageBlocksUnchangedSave(@Remote LocalRemote remote) {
        var key = document();
        var seeded = seed(remote, key, "approved", completed(Map.of("relevant", true)), Map.of("finding", "x"),
                completed(Map.of("answer", "y")));
        Map<String, @Nullable Object> drafted = new LinkedHashMap<>();
        drafted.put("title", "A title");
        drafted.put("owner", "owner");
        drafted.put("gdr", Map.of("state", "approved"));
        assertArrayEquals(DocumentTransitionsTest.data("A title", "owner", "approved"),
                new YamlDocumentCodec(StageOperationsTest.schema()).encode(drafted),
                "precondition: the draft of refinalize changes nothing, so the store runs no step");
        try (var fixture = open(remote, StageOperationsTest.definition(
                     StageOperationsTest.workflow(REFINALIZE, false)))) {
            var mainBefore = tip(remote.repository(), StoreReferences.MAIN);

            var result = perform(fixture, "refinalize", key);

            assertAll(
                    () -> assertEquals(STAGES_OPEN, result, "the open applicable stage named by the verification"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"),
                    () -> assertNothingFinalized(remote, key, mainBefore));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-2, GDR-FORMS-5: a resumed finalize with an applicable stage still open is refused")
    void openStageBlocksResumedFinalize(@Remote LocalRemote remote) {
        var key = document();
        var target = StoreReferences.target(key);
        var inReview = seed(remote, key, "review", completed(Map.of("relevant", true)), Map.of("finding", "x"),
                completed(Map.of("answer", "y")));
        Map<String, byte[]> approved = new LinkedHashMap<>();
        files(remote.repository(), target).forEach((path, content) -> approved.put(path, bytes(content)));
        approved.put(directory(key) + DocumentLayout.DOCUMENT_FILE, DocumentTransitionsTest.data("A title", "owner",
                "approved"));
        var saved = commit(remote.repository(), target, approved, inReview);
        try (var fixture = open(remote)) {
            var mainBefore = tip(remote.repository(), StoreReferences.MAIN);

            var result = perform(fixture, "approve", key);

            assertAll(
                    () -> assertEquals(STAGES_OPEN, result,
                            "the saved approved state entered from review is resumed and refused by the gate"),
                    () -> assertEquals(saved, tip(remote.repository(), target), "nothing saved"),
                    () -> assertNothingFinalized(remote, key, mainBefore));
        }
    }

    /** Asserts that {@code main} is unchanged and the document holds no version reference. */
    private static void assertNothingFinalized(LocalRemote remote, DocumentKey key, @Nullable ObjectId mainBefore) {
        assertAll(
                () -> assertEquals(mainBefore, tip(remote.repository(), StoreReferences.MAIN),
                        "nothing finalized onto main"),
                () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version reference"));
    }

    @Test
    @DisplayName("GDR-FORMS-2: a workflow without stages keeps the whole-document check")
    void withoutStagesWholeDocument(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, Map.of("relevant", false), Map.of(), null);
        var parsed = Workflow.parse("workflows/plain.yaml", bytes(StageOperationsTest.TRANSITIONS));
        assertTrue(parsed.isOk(), () -> "the workflow is read: " + parsed.detail());
        try (var fixture = open(remote, StageOperationsTest.definition(Objects.requireNonNull(parsed.value())))) {

            var result = perform(fixture, "submit", key);

            assertEquals(new Result.Refused(new ValidationResult.MandatoryFieldsMissing(
                    List.of("/assessment/finding"))), result, "no stage drops the pointer of a part");
        }
    }
}
