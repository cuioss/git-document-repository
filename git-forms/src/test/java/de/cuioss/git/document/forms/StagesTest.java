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

import static de.cuioss.git.document.forms.DocumentTransitionsTest.bytes;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.IndexContributor;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.Ulid;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The status of the stages of a document (GDR-FORMS-5): not applicable when its {@code when} does not hold, completed
 * when its part holds {@code completion}, open otherwise; a predecessor that does not apply counts as done; a
 * {@code when} on another part; and the index contributor that keeps only the state and the status per stage.
 * <p>
 * The workflow and the data are literals, being the contract; the keys are generated ULIDs.
 */
@DisplayName("Stages (GDR-FORMS-5)")
class StagesTest {

    /** triage always applies; assessment after triage when triage found the case relevant; response after both. */
    private static final String STAGES = """
            stages:
              - { name: triage, part: triage }
              - name: assessment
                part: assessment
                after: [triage]
                when: { field: /triage/relevant, equals: true }
              - { name: response, part: notes-part, after: [triage, assessment] }
            """;

    private static Stages stages() {
        return new Stages(definition());
    }

    private static DocumentDefinition definition() {
        String schema = WorkflowStagesTest.SCHEMA.replace("\"notes\": {\"type\": \"object\"}",
                "\"notes-part\": {\"type\": \"object\", \"gdr-split\": true}");
        return DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(),
                Objects.requireNonNull(FormSchema.parse("schemas/staged.schema.json", bytes(schema)).value()),
                WorkflowStagesTest.workflow(STAGES), WorkflowStagesTest.template());
    }

    private static Stage stage(String name) {
        return definition().stages().stages().stream().filter(stage -> stage.name().equals(name)).findFirst()
                .orElseThrow();
    }

    private static Map<String, Object> completed(Map<String, Object> part) {
        Map<String, Object> copy = new LinkedHashMap<>(part);
        copy.put("gdr", Map.of(Stages.COMPLETION, Map.of("at", "2026-12-01T09:00:00Z", "by", "p-7f3a2c")));
        return copy;
    }

    private static Map<String, @Nullable Object> data(@Nullable Map<String, Object> triage,
            @Nullable Map<String, Object> assessment) {
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("title", "A title");
        // the data a condition reads hold the state of the status under the reserved key
        data.put("gdr", Map.of("state", "review"));
        if (triage != null) {
            data.put("triage", triage);
        }
        if (assessment != null) {
            data.put("assessment", assessment);
        }
        return data;
    }

    @Test
    @DisplayName("GDR-FORMS-5: a stage is not applicable, open or completed, derived from the data")
    void threeStatuses() {
        var relevantOpen = data(Map.of("relevant", true), Map.of("finding", "x"));
        var irrelevant = data(completed(Map.of("relevant", false)), null);
        var relevantCompleted = data(completed(Map.of("relevant", true)), completed(Map.of("finding", "x")));

        assertAll(
                () -> assertEquals(Map.of("triage", StageStatus.OPEN, "assessment", StageStatus.OPEN, "response",
                        StageStatus.OPEN), stages().status(relevantOpen), "applicable, nothing completed"),
                () -> assertEquals(StageStatus.NOT_APPLICABLE, stages().status(irrelevant).get("assessment"),
                        "the condition on the triage part does not hold"),
                () -> assertEquals(StageStatus.NOT_APPLICABLE, Stages.status(stage("assessment"),
                        data(Map.of("relevant", false), completed(Map.of()))), "not applicable even with completion"),
                () -> assertEquals(StageStatus.COMPLETED, stages().status(relevantCompleted).get("assessment"),
                        "completion in the part"),
                () -> assertEquals(List.of("triage", "assessment", "response"), stages().openStages(relevantOpen),
                        "the open stages in workflow order"),
                () -> assertEquals(List.of("response"), stages().openStages(irrelevant),
                        "a stage that does not apply is not open"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a predecessor that does not apply counts as done, an open one is named")
    void predecessors() {
        var response = stage("response");
        var irrelevantDone = data(completed(Map.of("relevant", false)), null);
        var relevantOpen = data(completed(Map.of("relevant", true)), Map.of());
        var nothingDone = data(Map.of("relevant", true), Map.of());

        assertAll(
                () -> assertEquals(List.of(), stages().openPredecessors(response, irrelevantDone),
                        "triage completed, assessment not applicable"),
                () -> assertEquals(List.of("assessment"), stages().openPredecessors(response, relevantOpen),
                        "assessment applies and is open"),
                () -> assertEquals(List.of("triage", "assessment"), stages().openPredecessors(response, nothingDone),
                        "both open, in workflow order"),
                () -> assertEquals(List.of(), stages().openPredecessors(stage("triage"), nothingDone),
                        "no predecessors"));
    }

    @Test
    @DisplayName("GDR-FORMS-3: the contributor reads the fields and the parts of a document, not its attached files")
    void contributorReadsNoAttachedFile() {
        DocumentKey key = document();
        var contributor = DocumentIndex.contributor(definition());

        assertAll(
                () -> assertFalse(contributor.reads(directory(key) + "files/" + Ulid.next() + ".pdf"),
                        "an attached file is not read into memory"),
                () -> assertTrue(contributor.reads(directory(key) + DocumentLayout.DOCUMENT_FILE), "the fields"),
                () -> assertTrue(contributor.reads(directory(key) + "parts/triage.yaml"), "a part"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: the contributor keeps the state and the status per stage, joined with the parts")
    void contributor() {
        DocumentKey key = document();
        var codec = new YamlDocumentCodec(definition().schema());
        Map<String, byte[]> files = DocumentTransitionsTest.stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "T",
                "o", "review");
        files.put(directory(key) + "parts/triage.yaml", codec.part("triage").encode(completed(Map.of("relevant", false))));
        Map<String, byte[]> unreadablePart = new LinkedHashMap<>(files);
        unreadablePart.put(directory(key) + "parts/triage.yaml", bytes("relevant: [\n"));

        var entry = DocumentIndex.contributor(definition()).contribute(indexed(key, files));

        assertAll(
                () -> assertEquals(new DocumentEntry("review", null, Map.of("triage", StageStatus.COMPLETED,
                                        "assessment", StageStatus.NOT_APPLICABLE, "response", StageStatus.OPEN), Map.of(),
                                Set.of(), Set.of(), List.of(), List.of()), entry,
                        "the state and the statuses, no other data"),
                () -> assertEquals(List.of("triage", "assessment", "response"),
                        List.copyOf(Objects.requireNonNull(entry).stages().keySet()), "in workflow order"),
                () -> assertEquals(DocumentEntry.unreadable(), DocumentIndex.contributor(definition())
                        .contribute(indexed(key, unreadablePart)), "a part that cannot be decoded"),
                () -> assertNull(DocumentIndex.contributor(definition()).contribute(indexed(key, Map.of())), "no document file"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a condition that asks for the state reads the state of the status")
    void conditionOnTheState() {
        Map<String, @Nullable Object> stored = new LinkedHashMap<>();
        stored.put("title", "A title");
        var inReview = new Condition.Equals("/gdr/state", "review");

        assertAll(
                () -> assertTrue(inReview.holds(DocumentStatus.withState(stored, "review")),
                        "the state of the status, under the reserved key"),
                () -> assertFalse(inReview.holds(DocumentStatus.withState(stored, "approved")), "another state"),
                () -> assertFalse(inReview.holds(stored), "the file of the document alone holds no state"),
                () -> assertEquals(Map.of("title", "A title"), stored, "the data of the file are not changed"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a stage whose when asks for the state applies by the state of the status, through the"
            + " definition of the kind and the index")
    void stageWhenOnTheStateOfTheStatus() {
        DocumentKey key = document();
        String schema = WorkflowStagesTest.SCHEMA.replace("\"notes\": {\"type\": \"object\"}",
                "\"notes-part\": {\"type\": \"object\", \"gdr-split\": true}");
        var definition = DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(),
                Objects.requireNonNull(FormSchema.parse("schemas/staged.schema.json", bytes(schema)).value()),
                WorkflowStagesTest.workflow("""
                        stages:
                          - { name: triage, part: triage, when: { field: /gdr/state, equals: review } }
                        """), WorkflowStagesTest.template());
        String documentPath = directory(key) + DocumentLayout.DOCUMENT_FILE;

        var inReview = DocumentIndex.contributor(definition).contribute(indexed(key,
                DocumentTransitionsTest.stored(documentPath, "T", "o", "review")));
        var inDraft = DocumentIndex.contributor(definition).contribute(indexed(key,
                DocumentTransitionsTest.stored(documentPath, "T", "o", "draft")));
        var withoutStatus = DocumentIndex.contributor(definition).contribute(indexed(key,
                DocumentTransitionsTest.stored(documentPath, "T", "o", null)));

        assertAll(
                () -> assertEquals(Map.of("triage", StageStatus.OPEN), Objects.requireNonNull(inReview).stages(),
                        "the state the condition asks for"),
                () -> assertEquals(Map.of("triage", StageStatus.NOT_APPLICABLE),
                        Objects.requireNonNull(inDraft).stages(), "another state"),
                () -> assertEquals(Map.of("triage", StageStatus.NOT_APPLICABLE),
                        Objects.requireNonNull(withoutStatus).stages(), "the initial state of a document without a"
                                + " status"));
    }

    private static IndexContributor.Document indexed(DocumentKey key, Map<String, byte[]> files) {
        return new IndexContributor.Document(key, StoreReferences.target(key), files);
    }
}
