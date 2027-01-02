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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;


import de.cuioss.git.document.forms.Deadlines.Status;
import de.cuioss.git.document.forms.Deadlines.Tracked;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.IndexContributor;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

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

    /** The unit of the tests: {@code draft}, {@code review} and {@code approved}. */
    private static final String UNIT = """
            start draft

            state draft
                link next edit [noop] ()
                    mechanism intermediate-save
                    do doc.perform
                        performed -> draft
                link next submit [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review

            state review
                link next approve [noop] ()
                    mechanism finalize
                    do doc.perform
                        performed -> approved

            state approved terminal done success
            """;

    /** A report is due 72 hours after the incident became known, an answer three days after the day of receipt. */
    private static final String WORKFLOW = """
            deadlines:
              - { state: review, field: aware-at, offset: PT72H, met-by: reported-at }
              - { state: review, field: received-on, offset: P3D }
            """;

    @TempDir
    Path temp;

    private static FormSchema schema() {
        return Objects.requireNonNull(FormSchema.parse("schemas/incident.schema.json", bytes(SCHEMA)).value());
    }

    private static FormsResult<StageSet> parse(String text) {
        return StageSet.parse("workflows/w.yaml", bytes(text));
    }

    private static FormsResult<DocumentDefinition> define(String workflow) {
        return define(SCHEMA, workflow);
    }

    private static FormsResult<DocumentDefinition> define(String schema, String workflow) {
        return DocumentDefinition.of(DocumentTransitionsTest.perDocument(),
                Objects.requireNonNull(FormSchema.parse("schemas/incident.schema.json", bytes(schema)).value()),
                TestWorkflow.of(UNIT).units(), Objects.requireNonNull(parse(workflow).value()),
                DocumentTransitionsTest.template());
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
        return TestWorkflow.stored(directory(key) + DocumentLayout.DOCUMENT_FILE,
                new YamlDocumentCodec(schema()).encode(data), "review");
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
        var mismatch = new FormsResult<DocumentDefinition>(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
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
        // the earliest due instant belongs to the last key, so the order of the keys is not that of the list
        var keys = Stream.generate(DocumentTransitionsTest::document).limit(3)
                .sorted(Comparator.comparing(DocumentKey::id)).toList();
        var emptyReport = keys.getFirst();
        var reported = keys.get(1);
        var open = keys.getLast();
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
        var report = definition.stages().deadlines().getFirst();
        var answer = definition.stages().deadlines().get(1);
        var reportDue = Instant.parse("2026-03-13T08:30:00Z");
        var answerDue = Instant.parse("2026-03-13T00:00:00Z");
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                     new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
            value(fixture.writer().fetch());
            try (StoreIndex<DocumentEntry> index = value(StoreIndex.open(fixture.writer(),
                         Map.of(DocumentTransitionsTest.collection(definition.kind()), DocumentIndex.contributor(definition))))) {

                var before = statusesOf(deadlines.statuses(index, fixture.bareClone(), reportDue.minusMillis(1)));
                var listed = Objects.requireNonNull(
                        deadlines.statuses(index, fixture.bareClone(), reportDue).value());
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
                        () -> assertEquals(List.of(open, emptyReport, reported, open),
                                listed.stream().map(Tracked::key).toList(),
                                "the answer, due first, then the reports of one due instant by key"),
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
        var report = definition.stages().deadlines().getFirst();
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

    /** The schema with a split part {@code triage}, whose instants the pointers of the tests reach. */
    private static final String PART_SCHEMA = SCHEMA.replace("\"note\": {\"type\": \"string\"}", """
            "note": {"type": "string"},
            "triage": {"type": "object", "gdr-split": true,
                       "properties": {"aware-at": {"type": "string", "format": "date-time"},
                                      "reported-at": {"type": "string", "format": "date-time"},
                                      "day": {"$ref": "#/$defs/day"}, "note": {"type": "string"},
                                      "calls": {"type": "array", "items": {"type": "string", "format": "date-time"}}}}""");

    private static final String PART_WORKFLOW = WORKFLOW
            .replace("field: aware-at, offset: PT72H, met-by: reported-at",
                    "field: /triage/aware-at, offset: PT72H, met-by: /triage/reported-at");

    /** The files of a document in {@code review}, its part {@code triage} inline or split. */
    private static Map<String, byte[]> triaged(DocumentKey key, boolean split, String... lines) {
        Map<String, byte[]> files = new LinkedHashMap<>();
        String document = "title: An incident\n";
        if (split) {
            files.put(directory(key) + DocumentLayout.PARTS_DIRECTORY + "/triage.yaml",
                    bytes(String.join("\n", lines) + "\n"));
        } else {
            document += "triage:\n  " + String.join("\n  ", lines) + "\n";
        }
        files.putAll(TestWorkflow.stored(directory(key) + DocumentLayout.DOCUMENT_FILE, bytes(document), "review"));
        return files;
    }

    @Test
    @DisplayName("GDR-FORMS-6: a pointer into a part starts and ends a deadline, the part inline or split")
    void pointerIntoAPart(@Remote LocalRemote remote) {
        var main = DocumentTransitionsTest.seedMain(remote);
        var inline = document();
        var split = document();
        var met = document();
        var metInline = document();
        var emptyReport = document();
        var unaware = document();
        String aware = "aware-at: \"2026-03-10T08:30:00Z\"";
        Map.of(inline, triaged(inline, false, aware),
                split, triaged(split, true, aware),
                met, triaged(met, true, aware, "reported-at: \"2026-03-11T09:00:00Z\""),
                metInline, triaged(metInline, false, aware, "reported-at: \"2026-03-11T09:00:00Z\""),
                emptyReport, triaged(emptyReport, true, aware, "reported-at: \"\""),
                unaware, triaged(unaware, true, "note: nothing yet")).forEach((key, files) -> DeadlineBoundariesTest
                .commitAt(remote.repository(), StoreReferences.target(key), files, AWARE, main));
        var definition = Objects.requireNonNull(define(PART_SCHEMA, PART_WORKFLOW).value());
        var report = definition.stages().deadlines().getFirst();
        var due = Instant.parse("2026-03-13T08:30:00Z");
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                     new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
            value(fixture.writer().fetch());
            try (StoreIndex<DocumentEntry> index = value(StoreIndex.open(fixture.writer(),
                         Map.of(DocumentTransitionsTest.collection(definition.kind()), DocumentIndex.contributor(definition))))) {

                var before = DueSearch.due(definition, index, fixture.bareClone(), due.minusMillis(1));
                var found = DueSearch.due(definition, index, fixture.bareClone(), due);
                var statuses = statusesOf(new Deadlines(definition).statuses(index, fixture.bareClone(), due));

                assertAll(
                        () -> assertEquals(List.of(), value(before), "not due one millisecond before"),
                        () -> assertEquals(Stream.of(inline, split, emptyReport).map(DocumentKey::id).sorted()
                                .map(id -> new DueSearch.Due(new DocumentKey(inline.collection(), id), "review", report,
                                        due)).toList(), value(found), "the value of the part, wherever it is kept"),
                        () -> assertEquals(Map.of(
                                        new Tracked(inline, "review", report, due, Status.MISSED), true,
                                        new Tracked(split, "review", report, due, Status.MISSED), true,
                                        new Tracked(emptyReport, "review", report, due, Status.MISSED), true,
                                        new Tracked(met, "review", report, due, Status.MET), true,
                                        new Tracked(metInline, "review", report, due, Status.MET), true),
                                statuses, "met by the field of the part; a pointer that meets no value gives none"));
            }
        }
    }

    @Test
    @DisplayName("GDR-FORMS-6: field without offset takes a pointer too, and the entry keeps the value under that name")
    void pointerWithoutOffset() {
        var definition = Objects.requireNonNull(define(PART_SCHEMA, PART_WORKFLOW
                .replace("field: received-on, offset: P3D", "field: /triage/day")).value());
        var key = document();

        var entry = DocumentIndex.contributor(definition).contribute(new IndexContributor.Document(key,
                StoreReferences.target(key), triaged(key, true, "day: \"2026-03-10\"")));

        assertAll(
                () -> assertEquals(Map.of("/triage/day", "2026-03-10"), Objects.requireNonNull(entry).deadlineFields(),
                        "named as the workflow names it"),
                () -> assertEquals(Optional.of(Instant.parse("2026-03-10T00:00:00Z")), Deadlines.dueInstant(
                        new Deadline.DateField("/triage/day"), null, Objects.requireNonNull(entry).deadlineFields(),
                        AWARE), "due at the date"));
    }

    static Stream<Arguments> malformedPointers() {
        return Stream.of(Arguments.of("field: aware-at", "field: /triage/~2", "field"),
                Arguments.of("field: aware-at", "field: /triage~", "field"),
                Arguments.of("met-by: reported-at", "met-by: /triage/~x", "met-by"));
    }

    @ParameterizedTest(name = "GDR-FORMS-6: {1} is MALFORMED at load, naming the position and never the text")
    @MethodSource("malformedPointers")
    void malformedPointer(String plain, String pointer, String key) {
        assertEquals(new FormsResult<>(new FormsResult.PassedOn(StoreOutcome.MALFORMED), null,
                "workflows/w.yaml: deadlines[0]." + key + ": not a JSON Pointer"), parse(WORKFLOW.replace(plain, pointer)));
    }

    @Test
    @DisplayName("GDR-FORMS-6: a rule built in code refuses a malformed pointer as well")
    void malformedPointerInCode() {
        var hours = Duration.ofHours(72);
        var within = new Deadline.Within(hours);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> new Deadline.DateField("/a/~")),
                () -> assertThrows(IllegalArgumentException.class, () -> new Deadline.FieldOffset("/a/~2", hours)),
                () -> assertThrows(IllegalArgumentException.class, () -> new Deadline("review", within, null, "/~")),
                () -> assertEquals("a~2", new Deadline.DateField("a~2").field(), "a plain name is no pointer"));
    }

    @Test
    @DisplayName("GDR-FORMS-6: the offset check follows a pointer through properties and references")
    void offsetFollowsThePointer() {
        String behindReferences = PART_SCHEMA.replace("\"triage\": {\"type\": \"object\", \"gdr-split\": true,",
                "\"triage\": {\"$ref\": \"#/$defs/part\"}, \"other\": {\"type\": \"object\",")
                .replace("\"$defs\": {", "\"$defs\": {\"part\": {\"type\": \"object\", \"properties\": "
                        + "{\"aware-at\": {\"$ref\": \"#/$defs/moment\"}}}, \"moment\": {\"format\": \"date-time\"}, ");
        var mismatch = new FormsResult<DocumentDefinition>(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                null, "deadlines[1].offset: the field is not declared with the format date-time, or with the format"
                + " date for an offset of whole days");
        assertAll(
                () -> assertTrue(define(behindReferences, PART_WORKFLOW).isOk(), "each step behind a reference"),
                () -> assertTrue(define(PART_SCHEMA, PART_WORKFLOW.replace("field: received-on",
                        "field: /triage/day")).isOk(), "a date with whole days"),
                () -> assertTrue(define(PART_SCHEMA, PART_WORKFLOW.replace("field: received-on",
                        "field: /received-on")).isOk(), "a pointer to a top-level property"),
                () -> assertEquals(mismatch, define(PART_SCHEMA, PART_WORKFLOW.replace("field: received-on, offset: P3D",
                        "field: /triage/day, offset: PT72H")), "a date with a time part"),
                () -> assertEquals(mismatch, define(PART_SCHEMA, PART_WORKFLOW.replace("field: received-on",
                        "field: /triage/note")), "no date"),
                () -> assertEquals(mismatch, define(PART_SCHEMA, PART_WORKFLOW.replace("field: received-on",
                        "field: /triage/missing")), "not declared"),
                () -> assertEquals(mismatch, define(PART_SCHEMA, PART_WORKFLOW.replace("field: received-on",
                        "field: triage/day")), "a plain name with a slash is one top-level property"),
                () -> assertEquals(mismatch, define(PART_SCHEMA, PART_WORKFLOW.replace("field: received-on",
                        "field: /triage/calls/0")), "an item of a list is not followed"));
    }

    @ParameterizedTest(name = "GDR-FORMS-6: a property named by a number holds the field of an offset, type {0}: {1}")
    @CsvSource(delimiter = ';', value = {"\"type\": \"object\",;true", "\"type\": [\"object\", \"null\"],;true",
            "\"type\": \"array\",;false", "\"type\": [\"object\", \"array\"],;false", "'';false"})
    void offsetOnAPropertyNamedByANumber(String type, boolean accepted) {
        String declared = "{" + type + " \"properties\": {\"0\": {\"format\": \"date-time\"}},";

        assertEquals(accepted, define(PART_SCHEMA.replace("\"calls\": {\"type\": \"array\",", "\"calls\": " + declared),
                        PART_WORKFLOW.replace("field: received-on", "field: /triage/calls/0")).isOk(),
                "accepted only where the schema rules out a list");
    }

    static Stream<Arguments> marksOnThePointer() {
        String mark = "\"gdr-personal\": true, ";
        return Stream.of(
                Arguments.of("the field", PART_SCHEMA.replace("\"properties\": {\"aware-at\": {",
                        "\"properties\": {\"aware-at\": {" + mark), "/triage/aware-at"),
                Arguments.of("the part that holds it", PART_SCHEMA.replace("\"triage\": {",
                        "\"triage\": {" + mark), "/triage/aware-at"),
                Arguments.of("a schema a reference reaches", PART_SCHEMA.replace("{\"day\": {",
                        "{\"day\": {" + mark), "/triage/day"),
                Arguments.of("the items of a list", PART_SCHEMA.replace("\"items\": {",
                        "\"items\": {" + mark), "/triage/calls/0"));
    }

    @ParameterizedTest(name = "GDR-FORMS-21: a deadline field behind a pointer is refused with the mark on {0}")
    @MethodSource("marksOnThePointer")
    void markedFieldBehindAPointer(String what, String schema, String pointer) {
        String workflow = PART_WORKFLOW.replace("field: /triage/aware-at, offset: PT72H", "field: aware-at")
                .replace("field: received-on, offset: P3D", "field: " + pointer).replace("met-by: /triage/reported-at",
                "met-by: " + pointer);

        assertAll(
                () -> assertEquals(new FormsResult<>(new FormsResult.PassedOn(StoreOutcome.MALFORMED), null,
                                "deadlines[1].field: marked with gdr-personal, whose value the index would hold"),
                        define(schema, workflow), what),
                () -> assertTrue(define(schema, workflow.replace("{ state: review, field: " + pointer + " }",
                        "{ state: review, within: P3D }")).isOk(), "met-by may be marked: the index holds no value"));
    }

    @ParameterizedTest(name = "GDR-FORMS-6: a met-by field that holds {0} is set: {1}")
    @CsvSource({"false, true", "0, true", "[], true", "{}, true", "text, true", "'\"\"', false", "null, false"})
    void metByCountsEveryValueButNullAndAnEmptyText(String written, boolean met) {
        String schema = SCHEMA.replace("\"note\": {\"type\": \"string\"}", "\"note\": {}");
        var definition = Objects.requireNonNull(define(schema,
                WORKFLOW.replace("met-by: reported-at", "met-by: note")).value());
        var key = document();
        var path = directory(key) + DocumentLayout.DOCUMENT_FILE;

        var entry = DocumentIndex.contributor(definition).contribute(new IndexContributor.Document(key,
                StoreReferences.target(key), TestWorkflow.stored(path, bytes("note: " + written + "\n"), "review")));

        assertEquals(met ? Set.of(0) : Set.of(), Objects.requireNonNull(entry).met(), "the position of the deadline");
    }

    private static Map<Tracked, Boolean> statusesOf(FormsResult<List<Tracked>> statuses) {
        assertTrue(statuses.isOk(), () -> "read: " + statuses.detail());
        Map<Tracked, Boolean> found = new LinkedHashMap<>();
        Objects.requireNonNull(statuses.value()).forEach(tracked -> found.put(tracked, true));
        return found;
    }
}
