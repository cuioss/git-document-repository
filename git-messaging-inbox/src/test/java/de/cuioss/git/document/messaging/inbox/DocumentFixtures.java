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
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.forms.DocumentEntry;
import de.cuioss.git.document.forms.DocumentIndex;
import de.cuioss.git.document.forms.DocumentTemplate;
import de.cuioss.git.document.forms.DocumentTransitions.Definition;
import de.cuioss.git.document.forms.FormSchema;
import de.cuioss.git.document.forms.Kind;
import de.cuioss.git.document.forms.Workflow;
import de.cuioss.git.document.messaging.inbox.InboxFixtures.Persons;
import de.cuioss.git.document.messaging.inbox.InboxFixtures.Signing;
import de.cuioss.git.document.messaging.inbox.InboxFixtures.TestClock;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.git.document.store.TypedLink.DocumentLink;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import org.eclipse.jgit.lib.ObjectId;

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

    /** The kind {@code note}: two states with a role, and one deadline of every rule. */
    private static final String NOTE_WORKFLOW = """
            states:
              - draft
              - { name: review, notify: quality/reviewer }
              - { name: approval, notify: quality/approver }
              - closed
            transitions:
              - { id: submit,  from: draft,    to: review,   mechanism: save }
              - { id: forward, from: review,   to: approval, mechanism: save }
              - { id: close,   from: approval, to: closed,   mechanism: save }
            deadlines:
              - { state: review,   within: P14D }
              - { state: review,   within: P2D, when: { field: /urgent, equals: true } }
              - { state: draft,    field: answer-by }
              - { state: draft,    field: asked-on, offset: P7D, met-by: answered-on }
              - { state: approval, review-interval: P30D }
            """;

    /** The kind {@code memo}: a state with a role and a state without one, no deadline. */
    private static final String MEMO_WORKFLOW = """
            states:
              - { name: draft, notify: quality/reviewer }
              - closed
            transitions:
              - { id: close, from: draft, to: closed, mechanism: save }
            """;

    private DocumentFixtures() {
        // static fixtures only
    }

    static Definition notes() {
        return definition("note", "notes", NOTE_WORKFLOW);
    }

    static Definition memos() {
        return definition("memo", "memos", MEMO_WORKFLOW);
    }

    /** The kind {@code staged}: a stage in a state without a role, and a state with a role. */
    static Definition staged() {
        return definition("staged", "staged", """
                states:
                  - draft
                  - { name: review, notify: quality/reviewer }
                transitions:
                  - { id: submit, from: draft, to: review, mechanism: save }
                stages:
                  - { name: check, part: check }
                """);
    }

    /** The kind {@code parted}: a deadline that starts and ends with fields inside a part. */
    static Definition parted() {
        return definition("parted", "parted", """
                states: [draft, closed]
                transitions:
                  - { id: close, from: draft, to: closed, mechanism: save }
                deadlines:
                  - { state: draft, field: /check/asked-on, offset: P7D, met-by: /check/answered-on }
                """);
    }

    /** A kind whose workflow names no role. */
    static Definition quiet() {
        return definition("memo", "memos", "states: [draft, closed]\ntransitions: []\n");
    }

    private static Definition definition(String id, String collection, String workflow) {
        var kind = new Kind(id, "register", collection, "schemas/item.schema.json", "templates/item.adoc.tpl",
                "workflows/item.yaml", null);
        var schema = FormSchema.parse("schemas/item.schema.json", bytes(SCHEMA));
        var parsed = Workflow.parse("workflows/item.yaml", bytes(workflow));
        var template = DocumentTemplate.parse("templates/item.adoc.tpl", bytes("= {{title}}\n"));
        assertTrue(schema.isOk() && parsed.isOk() && template.isOk(),
                () -> "accepted: " + schema.detail() + ", " + parsed.detail() + ", " + template.detail());
        var defined = Definition.of(kind, Objects.requireNonNull(schema.value()), Objects.requireNonNull(parsed.value()),
                Objects.requireNonNull(template.value()));
        assertTrue(defined.isOk(), () -> "defined: " + defined.detail());
        return Objects.requireNonNull(defined.value());
    }

    static DocumentKey key(Definition definition) {
        var collection = DocumentIndex.contributors(List.of(definition)).keySet().iterator().next();
        return new DocumentKey(collection, Ulid.next());
    }

    static DocumentLink link(Definition definition, DocumentKey key) {
        return new DocumentLink("register", definition.kind().id(), key.id(), null);
    }

    /** The content of a document in a state, with further lines of YAML. */
    static String content(String state, String... lines) {
        return "title: " + word() + "\n" + String.join("\n", lines) + "\ngdr:\n  state: " + state + "\n";
    }

    /** One document on its working branch of a remote, saved version by version. */
    static final class Versions {

        private final LocalRemote remote;
        private final DocumentKey key;
        private ObjectId tip;

        Versions(LocalRemote remote, Definition definition) {
            this.remote = remote;
            this.key = DocumentFixtures.key(definition);
        }

        DocumentKey key() {
            return key;
        }

        Versions save(Instant at, String content) throws IOException {
            var files = Map.of(key.collection().name() + "/" + key.id() + "/document.yaml", bytes(content));
            tip = tip == null ? commit(remote.repository(), StoreReferences.target(key), files, at)
                    : commit(remote.repository(), StoreReferences.target(key), files, at, tip);
            return this;
        }
    }

    /** The searches of one repository over a clone of their own. */
    record Searches(StoreWriter writer, StoreIndex<DocumentEntry> index, Persons persons, WorkflowTasks tasks,
    DueNotifications due) implements AutoCloseable {

        static Searches open(LocalRemote remote, Path temp, Definition... definitions) {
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
