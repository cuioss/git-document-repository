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
package de.cuioss.git.document.messaging.inbox;

import static de.cuioss.git.document.messaging.inbox.InboxFixtures.*;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.forms.DocumentDefinition;
import de.cuioss.git.document.forms.DocumentEntry;
import de.cuioss.git.document.forms.DocumentIndex;
import de.cuioss.git.document.forms.DocumentTemplate;
import de.cuioss.git.document.forms.DocumentUnits;
import de.cuioss.git.document.forms.FormSchema;
import de.cuioss.git.document.forms.Kind;
import de.cuioss.git.document.forms.Numbering;
import de.cuioss.git.document.forms.StageSet;
import de.cuioss.git.document.messaging.inbox.InboxFixtures.Persons;
import de.cuioss.git.document.messaging.inbox.InboxFixtures.Signing;
import de.cuioss.git.document.messaging.inbox.InboxFixtures.TestClock;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.git.document.store.TypedLink.DocumentLink;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.test.generator.Generators;
import org.eclipse.jgit.lib.ObjectId;
import org.jspecify.annotations.Nullable;

/** Two kinds of documents in one repository, their versions on a remote, and the searches over them. */
final class DocumentFixtures {

    static final String DRAFT = "draft";
    static final String REVIEW = "review";
    static final String APPROVAL = "approval";
    static final String CLOSED = "closed";

    static final Membership REVIEWER = new Membership("quality", "reviewer");
    static final Membership APPROVER = new Membership("quality", "approver");

    private static final String SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"title": {"type": "string"}, "urgent": {"type": "boolean"},
                            "answer-by": {"type": "string", "format": "date"},
                            "asked-on": {"type": "string", "format": "date"},
                            "answered-on": {"type": "string", "format": "date"},
                            "check": {"type": "object", "gdr-split": true,
                                      "properties": {"asked-on": {"type": "string", "format": "date"},
                                                     "answered-on": {"type": "string", "format": "date"}}}}}
            """;

    /** The lines of a unit before its start state; a status names the unit by this id and version. */
    private static final String UNIT_HEAD = """
            ---
            type: document
            ---
            workflow default version 1 format 1
            scope document
            """;

    /** The kind {@code note}: two states with a role. */
    private static final String NOTE_WORKFLOW = """
            start draft

            state draft
                link next submit [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review

            state review
                notify quality/reviewer
                link next forward [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> approval

            state approval
                notify quality/approver
                link next close [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> closed

            state closed terminal done success
            """;

    /** The deadlines of the kind {@code note}: one of every rule. */
    private static final String NOTE_DEADLINES = """
            deadlines:
              - { state: review,   within: P14D }
              - { state: review,   within: P2D, when: { field: /urgent, equals: true } }
              - { state: draft,    field: answer-by }
              - { state: draft,    field: asked-on, offset: P7D, met-by: answered-on }
              - { state: approval, review-interval: P30D }
            """;

    /** The kind {@code memo}: a state with a role and a state without one, no deadline. */
    private static final String MEMO_WORKFLOW = """
            start draft

            state draft
                notify quality/reviewer
                link next close [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> closed

            state closed terminal done success
            """;

    /** Two states, neither with a role. */
    private static final String PLAIN_WORKFLOW = """
            start draft

            state draft
                link next close [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> closed

            state closed terminal done success
            """;

    /** A state with a role that calls the review of the library. */
    private static final String REVIEWED_WORKFLOW = """
            start draft

            state draft
                link next submit [noop] ()
                    do doc.perform
                        performed -> review

            state review
                notify quality/reviewer
                call document.review(approvals = 1)
                    finalized -> approved
                    withdrawn -> draft

            state approved terminal done success
                finalized
            """;

    private DocumentFixtures() {
        // static fixtures only
    }

    static DocumentDefinition notes() {
        return definition("note", "notes", NOTE_WORKFLOW, NOTE_DEADLINES);
    }

    /** The kind {@code risk}: a numbered kind, whose documents share one branch. */
    static DocumentDefinition risks() {
        return definition("risk", "risks", NOTE_WORKFLOW, NOTE_DEADLINES, new Numbering("R-", 3));
    }

    static DocumentDefinition memos() {
        return definition("memo", "memos", MEMO_WORKFLOW, null);
    }

    /** The kind {@code reviewed}: the state {@code review} names a role and calls the review. */
    static DocumentDefinition reviewed() {
        return definition("reviewed", "reviewed", REVIEWED_WORKFLOW, null);
    }

    /** The kind {@code staged}: a stage in a state without a role, and a state with a role. */
    static DocumentDefinition staged() {
        return definition("staged", "staged", """
                start draft

                state draft
                    link next submit [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> review

                state review terminal done success
                    notify quality/reviewer
                """, """
                stages:
                  - { name: check, part: check }
                """);
    }

    /** The kind {@code parted}: a deadline that starts and ends with fields inside a part. */
    static DocumentDefinition parted() {
        return definition("parted", "parted", PLAIN_WORKFLOW, """
                deadlines:
                  - { state: draft, field: /check/asked-on, offset: P7D, met-by: /check/answered-on }
                """);
    }

    /** A kind whose workflow names no role. */
    static DocumentDefinition quiet() {
        return definition("memo", "memos", PLAIN_WORKFLOW, null);
    }

    /**
     * The definition of a kind, asserted to be created.
     *
     * @param unit   the unit of the kind from its start state on
     * @param stages the stages and deadlines of the kind, or {@code null} for none
     */
    private static DocumentDefinition definition(String id, String collection, String unit, @Nullable String stages) {
        return definition(id, collection, unit, stages, null);
    }

    private static DocumentDefinition definition(String id, String collection, String unit, @Nullable String stages,
            @Nullable Numbering numbering) {
        var kind = new Kind(id, "register", collection, "schemas/item.schema.json", "templates/item.adoc.tpl",
                "workflows/item.cwf", numbering);
        var schema = FormSchema.parse("schemas/item.schema.json", bytes(SCHEMA));
        var units = DocumentUnits.parse("workflows/item.cwf", bytes(UNIT_HEAD + unit));
        var staged = stages == null ? null : StageSet.parse("workflows/item-stages.yaml", bytes(stages));
        var template = DocumentTemplate.parse("templates/item.adoc.tpl", bytes("= {{title}}\n"));
        assertTrue(schema.isOk() && units.isOk() && template.isOk(),
                () -> "accepted: " + schema.detail() + ", " + units.detail() + ", " + template.detail());
        assertTrue(staged == null || staged.isOk(), () -> "accepted: " + Objects.requireNonNull(staged).detail());
        var defined = DocumentDefinition.of(kind, Objects.requireNonNull(schema.value()),
                Objects.requireNonNull(units.value()),
                staged == null ? StageSet.none() : Objects.requireNonNull(staged.value()),
                Objects.requireNonNull(template.value()));
        assertTrue(defined.isOk(), () -> "defined: " + defined.detail());
        return Objects.requireNonNull(defined.value());
    }

    static DocumentKey key(DocumentDefinition definition) {
        var collection = DocumentIndex.contributors(List.of(definition)).keySet().iterator().next();
        return new DocumentKey(collection, collection.kind() == DocumentCollection.Kind.NUMBERED
                ? "R-%03d".formatted(Generators.integers(1, 999).next()) : Ulid.next());
    }

    static DocumentLink link(DocumentDefinition definition, DocumentKey key) {
        return new DocumentLink("register", definition.kind().id(), key.id());
    }

    /**
     * A version of a document: the text of its file and the state its status names.
     *
     * @param text  the content of the file of the document, which names no state
     * @param state the state
     */
    record Content(String text, String state) {
    }

    /** The content of a document in a state, with further lines of YAML. */
    static Content content(String state, String... lines) {
        return new Content("title: " + word() + "\n" + String.join("\n", lines) + "\n", state);
    }

    /** The content of the status of a document in a state, as a save of the library writes it. */
    static byte[] status(String state) {
        return bytes("unit: default@1\nstate: " + state + "\n");
    }

    /** One document on a branch of a remote, by default the one its kind is saved to, saved version by version. */
    static final class Versions {

        private final LocalRemote remote;
        private final DocumentKey key;
        private final String branch;
        private ObjectId tip;
        private byte @Nullable [] status;

        Versions(LocalRemote remote, DocumentDefinition definition) {
            this(remote, DocumentFixtures.key(definition), null);
        }

        private Versions(LocalRemote remote, DocumentKey key, @Nullable String branch) {
            this.remote = remote;
            this.key = key;
            this.branch = branch == null ? StoreReferences.target(key) : branch;
        }

        /** A document on {@code main} without a working branch, as a finalize leaves it. */
        static Versions onMain(LocalRemote remote, DocumentDefinition definition) {
            return new Versions(remote, DocumentFixtures.key(definition), StoreReferences.MAIN);
        }

        DocumentKey key() {
            return key;
        }

        /** Saves a version in the state of the content. */
        Versions save(Instant at, Content content) throws IOException {
            status = DocumentFixtures.status(content.state());
            return save(at, content.text());
        }

        /** Saves a version while the review the state {@code review} calls is open. */
        Versions saveInReview(Instant at, String text) throws IOException {
            status = bytes("""
                    unit: default@1
                    state: asked
                    calls:
                      - unit: document.review@1
                        entry: review
                        state: review
                        args:
                          approvals: 1
                    """);
            return save(at, text);
        }

        /** Saves a version whose file holds the text, beside the status of the version before it, if there is one. */
        Versions save(Instant at, String text) throws IOException {
            String directory = key.collection().name() + "/" + key.id() + "/";
            Map<String, byte[]> files = new LinkedHashMap<>();
            files.put(directory + "document.yaml", bytes(text));
            if (status != null) {
                files.put(directory + "gdr/status.yaml", status);
            }
            tip = tip == null ? commit(remote.repository(), branch, files, at)
                    : commit(remote.repository(), branch, files, at, tip);
            return this;
        }
    }

    /** The searches of one repository over a clone of their own. */
    record Searches(StoreWriter writer, StoreIndex<DocumentEntry> index, Persons persons, WorkflowTasks tasks,
    DueNotifications due) implements AutoCloseable {

        static Searches open(LocalRemote remote, Path temp, DocumentDefinition... definitions) {
            var kinds = List.of(definitions);
            var persons = new Persons();
            var writer = InboxFixtures.writer(remote, temp, new Signing(), persons, new TestClock());
            var index = value(StoreIndex.open(writer, DocumentIndex.contributors(kinds)));
            return new Searches(writer, index, persons,
                    new WorkflowTasks(kinds, index, writer.repository(), persons.directory()),
                    new DueNotifications(kinds, index, writer.repository()));
        }

        @Override
        public void close() {
            index.close();
            writer.close();
        }
    }
}
