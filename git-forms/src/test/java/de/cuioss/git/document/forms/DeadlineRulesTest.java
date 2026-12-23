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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.forms.Deadlines.Status;
import de.cuioss.git.document.forms.Deadlines.Tracked;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The deadline rules on a field (GDR-FORMS-6): a deadline counted from a date-time field plus an offset, and from a
 * date field plus an offset of whole days counted from the start of that day in UTC; {@code met-by}, which ends a
 * deadline once its field holds a value; the computed status {@code OPEN}, {@code MET} or {@code MISSED} of every
 * deadline of a document over a real index of a local remote, of which the due search of {@link DocumentIndex} lists the missed ones;
 * and the refusal at load of an offset on a field the schema does not declare as a date.
 * <p>
 * The instants, rules, workflows and details are literals, being the contract; the keys are generated ULIDs.
 */
@DisplayName("Deadlines, the rules on a field (GDR-FORMS-6)")
class DeadlineRulesTest {

    /** The instant the incident of the tests became known. */
    private static final Instant AWARE = Instant.parse("2026-03-10T08:30:00Z");

    private static final String SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "$defs": {"day": {"type": "string", "format": "date"}},
             "properties": {"title": {"type": "string"}, "owner": {"type": "string"},
                            "aware-at": {"type": "string", "format": "date-time"},
                            "reported-at": {"type": ["string", "null"], "format": "date-time"},
                            "received-on": {"$ref": "#/$defs/day"},
                            "note": {"type": "string"}}}
            """;

    /** A report is due 72 hours after the incident became known, an answer three days after the day of receipt. */
    private static final String WORKFLOW = """
            states: [draft, review, approved]
            transitions:
              - { id: edit,    from: draft,  to: draft,    mechanism: intermediate-save }
              - { id: submit,  from: draft,  to: review,   mechanism: save }
              - { id: approve, from: review, to: approved, mechanism: finalize }
            deadlines:
              - { state: review, field: aware-at, offset: PT72H, met-by: reported-at }
              - { state: review, field: received-on, offset: P3D }
            """;

    @TempDir
    Path temp;

    private static FormSchema schema() {
        return Objects.requireNonNull(FormSchema.parse("schemas/incident.schema.json", bytes(SCHEMA)).value());
    }

    private static FormsResult<Workflow> parse(String text) {
        return Workflow.parse("workflows/w.yaml", bytes(text));
    }

    private static FormsResult<DocumentTransitions.Definition> define(String workflow) {
        return define(SCHEMA, workflow);
    }

    private static FormsResult<DocumentTransitions.Definition> define(String schema, String workflow) {
        return DocumentTransitions.Definition.of(DocumentTransitionsTest.perDocument(),
                Objects.requireNonNull(FormSchema.parse("schemas/incident.schema.json", bytes(schema)).value()),
                Objects.requireNonNull(parse(workflow).value()), DocumentTransitionsTest.template());
    }

    /** The file of a document in {@code review} with the given fields, {@code null} values left out. */
    private static Map<String, byte[]> incident(DocumentKey key, @Nullable String awareAt, @Nullable String reportedAt,
            @Nullable String receivedOn) {
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("title", "An incident");
        data.put("owner", "owner");
        if (awareAt != null) {
            data.put("aware-at", awareAt);
        }
        if (reportedAt != null) {
            data.put("reported-at", reportedAt);
        }
        if (receivedOn != null) {
            data.put("received-on", receivedOn);
        }
        data.put("gdr", Map.of("state", "review"));
        return Map.of(directory(key) + DocumentLayout.DOCUMENT_FILE, new YamlDocumentCodec(schema()).encode(data));
    }

    @Test
    @DisplayName("GDR-FORMS-6: a field with an offset is due at the date-time plus the offset, a date from the start"
            + " of its day in UTC")
    void offsetArithmetic() {
        var hours = new Deadline.FieldOffset("aware-at", Duration.ofHours(72));
        var days = new Deadline.FieldOffset("received-on", Period.ofDays(3));

        assertAll(
                () -> assertEquals(Optional.of(Instant.parse("2026-03-13T08:30:00Z")), Deadlines.dueInstant(hours, null,
                        Map.of("aware-at", "2026-03-10T08:30:00Z"), AWARE), "72 hours after the date-time"),
                () -> assertEquals(Optional.of(Instant.parse("2026-03-13T08:30:00Z")), Deadlines.dueInstant(hours, null,
                        Map.of("aware-at", "2026-03-10T10:30:00+02:00"), AWARE), "an offset of the zone is kept"),
                () -> assertEquals(Optional.of(Instant.parse("2026-03-13T00:00:00Z")), Deadlines.dueInstant(days, null,
                        Map.of("received-on", "2026-03-10"), AWARE), "three days from the start of the day in UTC"),
                () -> assertEquals(Optional.empty(), Deadlines.dueInstant(hours, AWARE, Map.of(), AWARE),
                        "no deadline while the field is not set, whenever the state was entered"),
                () -> assertEquals(Optional.empty(), Deadlines.dueInstant(hours, null, Map.of("aware-at", "soon"),
                        AWARE), "no deadline for a value that is no date"));
    }

    @Test
    @DisplayName("GDR-FORMS-6: the workflow reads offset and met-by; an offset stands only with field")
    void rulesInTheWorkflowFile() {
        var deadlines = Objects.requireNonNull(parse(WORKFLOW).value()).deadlines("review");
        var malformed = new FormsResult.PassedOn(StoreOutcome.MALFORMED);

        assertAll(
                () -> assertEquals(List.of(
                                new Deadline("review", new Deadline.FieldOffset("aware-at", Duration.ofHours(72)), null,
                                        "reported-at"),
                                new Deadline("review", new Deadline.FieldOffset("received-on", Period.ofDays(3)), null, null)),
                        deadlines, "the rules of the file"),
                () -> assertEquals(new FormsResult<>(malformed, null, "workflows/w.yaml: deadlines[0].offset: only"
                                + " with field"),
                        parse(WORKFLOW.replace("field: aware-at, offset: PT72H", "within: P3D, offset: PT72H")),
                        "an offset on another rule"),
                () -> assertEquals(new FormsResult<>(malformed, null, "workflows/w.yaml: deadlines[0].offset: not a"
                                + " positive ISO 8601 duration"),
                        parse(WORKFLOW.replace("offset: PT72H", "offset: three days")), "no duration"),
                () -> assertEquals(malformed, parse(WORKFLOW.replace("met-by: reported-at", "met-by: 7")).outcome(),
                        "a met-by that is no name"));
    }

    @Test
    @DisplayName("GDR-FORMS-6: an offset on a field the schema does not declare as a date is MALFORMED at load")
    void offsetNeedsADateField() {
        var mismatch = new FormsResult<DocumentTransitions.Definition>(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                null, "deadlines[1].offset: the field is not declared with the format date-time, or with the format"
                + " date for an offset of whole days");

        assertAll(
                () -> assertTrue(define(WORKFLOW).isOk(), "a date-time field with hours, a date field with days"),
                () -> assertTrue(define(SCHEMA.replace("{\"$ref\": \"#/$defs/day\"},",
                                "{\"$ref\": \"#/$defs/alias\"},").replace("\"$defs\": {", "\"$defs\": {\"alias\": "
                                + "{\"$ref\": \"#/$defs/day\"}, "), WORKFLOW).isOk(),
                        "a format the property reaches through a reference to a reference"),
                () -> assertTrue(define(WORKFLOW.replace("field: received-on, offset: P3D",
                        "field: aware-at, offset: P3D")).isOk(), "a date-time field takes whole days as well"),
                () -> assertEquals(mismatch, define(WORKFLOW.replace("offset: P3D", "offset: PT72H")),
                        "a date field with an offset that has a time part"),
                () -> assertEquals(mismatch, define(WORKFLOW.replace("field: received-on", "field: note")),
                        "a field without a date format"),
                () -> assertEquals(mismatch, define(WORKFLOW.replace("field: received-on", "field: missing")),
                        "a field the schema does not declare"),
                () -> assertTrue(define(WORKFLOW.replace("field: received-on, offset: P3D", "field: note")).isOk(),
                        "a field without an offset is not compared"));
    }

    @Test
    @DisplayName("GDR-FORMS-6: every deadline of a document has a computed status; due lists the missed ones")
    void statusOverTheIndex(@Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        var open = document();
        var reported = document();
        var emptyReport = document();
        DeadlineBoundariesTest.commitAt(remote.repository(), StoreReferences.target(open),
                incident(open, "2026-03-10T08:30:00Z", null, "2026-03-10"), AWARE, main);
        DeadlineBoundariesTest.commitAt(remote.repository(), StoreReferences.target(reported),
                incident(reported, "2026-03-10T08:30:00Z", "2026-03-11T09:00:00Z", null), AWARE, main);
        DeadlineBoundariesTest.commitAt(remote.repository(), StoreReferences.target(emptyReport),
                incident(emptyReport, "2026-03-10T08:30:00Z", "", null), AWARE, main);
        // a report without the field its deadline counts from: no due instant, so no deadline to meet
        var reportedUnaware = document();
        DeadlineBoundariesTest.commitAt(remote.repository(), StoreReferences.target(reportedUnaware),
                incident(reportedUnaware, null, "2026-03-11T09:00:00Z", null), AWARE, main);
        var definition = Objects.requireNonNull(define(WORKFLOW).value());
        var deadlines = new Deadlines(definition);
        var report = definition.workflow().deadlines().getFirst();
        var answer = definition.workflow().deadlines().get(1);
        var reportDue = Instant.parse("2026-03-13T08:30:00Z");
        var answerDue = Instant.parse("2026-03-13T00:00:00Z");
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                     new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
            value(fixture.writer().fetch());
            try (StoreIndex<DocumentEntry> index = value(StoreIndex.open(fixture.writer(),
                         Map.of(DocumentTransitionsTest.collection(definition.kind()), DocumentIndex.contributor(definition))))) {

                var before = statusesOf(deadlines.statuses(index, fixture.bareClone(), reportDue.minusMillis(1)));
                var atDue = statusesOf(deadlines.statuses(index, fixture.bareClone(), reportDue));
                var due = DueSearch.due(definition, index, fixture.bareClone(), reportDue);

                assertAll(
                        () -> assertEquals(Map.of(
                                        new Tracked(open, "review", report, reportDue, Status.OPEN), true,
                                        new Tracked(open, "review", answer, answerDue, Status.MISSED), true,
                                        new Tracked(reported, "review", report, reportDue, Status.MET), true,
                                        new Tracked(emptyReport, "review", report, reportDue, Status.OPEN), true),
                                before, "one millisecond before the report is due: open, the answer missed, a"
                                + " reported one met, an empty report not met, no deadline without its field, also"
                                + " not a met one"),
                        () -> assertEquals(Map.of(
                                        new Tracked(open, "review", report, reportDue, Status.MISSED), true,
                                        new Tracked(open, "review", answer, answerDue, Status.MISSED), true,
                                        new Tracked(reported, "review", report, reportDue, Status.MET), true,
                                        new Tracked(emptyReport, "review", report, reportDue, Status.MISSED), true),
                                atDue, "at the due instant: missed, the bound inclusive; a met deadline stays met"),
                        () -> assertEquals(3, Objects.requireNonNull(due.value()).size(), "the missed deadlines"),
                        () -> assertTrue(Objects.requireNonNull(due.value()).stream().noneMatch(
                                found -> found.key().equals(reported)), "a met deadline is not due"),
                        () -> assertTrue(Objects.requireNonNull(due.value()).contains(
                                new DueSearch.Due(open, "review", report, reportDue)), "a missed deadline is due"));
            }
        }
    }

    @Test
    @DisplayName("GDR-FORMS-6: met-by is read from the document as its parts make it, also for a split property")
    void metByASplitPart(@Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        String schema = SCHEMA.replace("\"note\": {\"type\": \"string\"}", "\"note\": {\"type\": \"string\"},"
                + " \"report\": {\"type\": \"object\", \"" + FormSchema.SPLIT + "\": true,"
                + " \"properties\": {\"reference\": {\"type\": \"string\"}}}");
        var definition = Objects.requireNonNull(define(schema,
                WORKFLOW.replace("met-by: reported-at", "met-by: report")).value());
        var open = document();
        var reported = document();
        Map<String, byte[]> withPart = new LinkedHashMap<>(incident(reported, "2026-03-10T08:30:00Z", null, null));
        withPart.put(directory(reported) + DocumentLayout.PARTS_DIRECTORY + "/report.yaml",
                bytes("reference: R-1\n"));
        DeadlineBoundariesTest.commitAt(remote.repository(), StoreReferences.target(open),
                incident(open, "2026-03-10T08:30:00Z", null, null), AWARE, main);
        DeadlineBoundariesTest.commitAt(remote.repository(), StoreReferences.target(reported), withPart, AWARE, main);
        var deadlines = new Deadlines(definition);
        var report = definition.workflow().deadlines().getFirst();
        var reportDue = Instant.parse("2026-03-13T08:30:00Z");
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                     new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
            value(fixture.writer().fetch());
            try (StoreIndex<DocumentEntry> index = value(StoreIndex.open(fixture.writer(),
                         Map.of(DocumentTransitionsTest.collection(definition.kind()), DocumentIndex.contributor(definition))))) {

                var statuses = statusesOf(deadlines.statuses(index, fixture.bareClone(), reportDue));

                assertEquals(Map.of(
                                new Tracked(open, "review", report, reportDue, Status.MISSED), true,
                                new Tracked(reported, "review", report, reportDue, Status.MET), true),
                        statuses, "the part of the document holds the property, so its deadline is met");
            }
        }
    }

    private static Map<Tracked, Boolean> statusesOf(FormsResult<List<Tracked>> statuses) {
        assertTrue(statuses.isOk(), () -> "read: " + statuses.detail());
        Map<Tracked, Boolean> found = new LinkedHashMap<>();
        Objects.requireNonNull(statuses.value()).forEach(tracked -> found.put(tracked, true));
        return found;
    }
}
