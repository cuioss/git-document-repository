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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.logging.LogRecord;
import java.util.stream.Collectors;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.Trailer;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * No secret reaches a log record or a detail of a transition (GDR-NFR-3): with every log record captured down to
 * trace, a transition performed, refused for missing fields, refused as invalid and refused by the verifier names no
 * pseudonym, no attested value, no value of the data and no JSON Pointer, and a verifier that throws makes the
 * transition propagate its exception unchanged, with nothing written and no log record carrying its message; the
 * findings travel as data of the result only.
 * <p>
 * The pseudonym, the attested values, the message of the exception and the data values are generated, long enough to
 * appear nowhere by chance; the outcomes are the specified vocabulary.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("Transitions keep secrets out of logs and details (GDR-NFR-3)")
class TransitionSecretsTest {

    private static final TypedGenerator<String> WORDS =
            Generators.uniqueValues(Generators.strings("abcdefghijklmnopqrstuvwxyz", 16, 24));

    @TempDir
    Path temp;

    /** Every text a captured log record carries: message, parameters and the chain of its throwable. */
    private static List<String> logTexts() {
        List<String> texts = new ArrayList<>();
        for (LogRecord logRecord : TestLoggerFactory.getTestHandler().getRecords()) {
            texts.add(String.valueOf(logRecord.getMessage()));
            Object[] parameters = logRecord.getParameters();
            if (parameters != null) {
                for (Object parameter : parameters) {
                    texts.add(String.valueOf(parameter));
                }
            }
            for (Throwable thrown = logRecord.getThrown(); thrown != null; thrown = thrown.getCause()) {
                texts.add(String.valueOf(thrown));
            }
        }
        return texts;
    }

    @Test
    @DisplayName("GDR-NFR-3: no outcome or log line carries a pseudonym, an attested value, a data value or a pointer")
    void nothingLeaks(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        var key = DocumentTransitionsTest.document();
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var pseudonym = "p" + WORDS.next();
        var author = TestPersons.caller(pseudonym);
        var title = WORDS.next();
        var owner = WORDS.next();
        var tooLong = WORDS.next() + "x".repeat(40);
        var requestId = WORDS.next();
        var subject = WORDS.next();
        var attestation = DocumentTransitionsTest.value(Attestation.of(new Trailer("Request-Id", requestId),
                new Trailer("Subject", subject)));
        var failure = "verifier-" + WORDS.next();
        Deque<VerificationResult> decisions = new ArrayDeque<>(List.of(VerificationResult.NOT_VERIFIED));
        IdentityVerifier verifier = request -> {
            if (decisions.isEmpty()) {
                decisions.add(VerificationResult.VERIFIED);
                throw new IllegalStateException(failure + " " + requestId);
            }
            return decisions.removeFirst();
        };
        List<String> details = new ArrayList<>();

        try (var fixture = DocumentTransitionsTest.open(temp, remote,
                     DocumentTransitionsTest.perDocumentDefinition(Workflow.defaultWorkflow()),
                     new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE), verifier)) {
            var missing = fixture.perform(author, attestation, key, "submit",
                    List.of(new GitTreeEdit.Put(document, data(title, null, null))));
            var invalid = fixture.perform(author, attestation, key, "submit",
                    List.of(new GitTreeEdit.Put(document, data(tooLong, owner, null))));
            var edited = fixture.perform(author, attestation, key, "edit", List.of(new GitTreeEdit.Put(document,
                    data(title, owner, null)), new GitTreeEdit.Put(directory(key) + "narrative/summary.adoc",
                    bytes(WORDS.next() + "\n"))));
            var submitted = fixture.perform(author, attestation, key, "submit", List.of());
            var notVerified = fixture.perform(author, attestation, key, "approve", List.of());
            var beforeThrow = DocumentTransitionsTest.tip(remote.repository(), StoreReferences.target(key));
            var thrown = assertThrows(IllegalStateException.class,
                    () -> fixture.perform(author, attestation, key, "approve", List.of()),
                    "the verifier's exception propagates unchanged");
            var afterThrow = DocumentTransitionsTest.tip(remote.repository(), StoreReferences.target(key));
            var approved = fixture.perform(author, attestation, key, "approve", List.of());
            for (DocumentTransitions.Result result : List.of(missing, invalid, edited, submitted, notVerified,
                    approved)) {
                result.detail().ifPresent(details::add);
            }

            List<String> texts = new ArrayList<>(logTexts());
            texts.addAll(details);
            assertAll(
                    () -> assertEquals(FormsOutcome.MANDATORY_FIELDS_MISSING, missing.outcome(), "missing"),
                    () -> assertEquals(FormsOutcome.INVALID, invalid.outcome(), "invalid"),
                    () -> assertEquals(FormsOutcome.OK, edited.outcome(), "edited"),
                    () -> assertEquals(FormsOutcome.OK, submitted.outcome(), "submitted"),
                    () -> assertEquals(FormsOutcome.IDENTITY_NOT_VERIFIED, notVerified.outcome(), "not verified"),
                    () -> assertEquals(failure + " " + requestId, thrown.getMessage(),
                            "the verifier's own exception, not a wrapper"),
                    () -> assertEquals(beforeThrow, afterThrow, "nothing written before the verifier threw"),
                    () -> assertEquals(FormsOutcome.OK, approved.outcome(), "approved"),
                    () -> assertFalse(details.isEmpty(), "the refusals carry details"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO,
                            GitFormsLogMessages.INFO.TRANSITION_NOT_PERFORMED.resolveIdentifierString()),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO,
                            GitFormsLogMessages.INFO.TRANSITION_PERFORMED.resolveIdentifierString()));
            for (String secret : List.of(pseudonym, title, owner, tooLong, requestId, subject, failure, "/owner",
                    "/title")) {
                assertTrue(texts.stream().noneMatch(text -> text.contains(secret)),
                        () -> "a log record or a detail carries a pseudonym, an attested value, a message of the "
                                + "verifier, a data value or a pointer");
            }
        }
    }

    /** A schema with a marked text, a marked reference to a catalog, and a free-form map of marked values. */
    private static final String MARKED_SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object", "required": ["owner"],
             "properties": {"title": {"type": "string"},
                            "owner": {"type": "string", "maxLength": 40, "gdr-personal": true},
                            "contact": {"type": "string", "format": "gdr-link", "gdr-personal": true},
                            "phones": {"type": "object", "additionalProperties":
                                       {"type": "string", "maxLength": 40, "gdr-personal": true}}}}
            """;

    private static byte[] marked(String owner, String phoneOf, String phone) {
        return bytes("title: A title\nowner: " + owner + "\nphones:\n  " + phoneOf + ": " + phone + "\n");
    }

    @Test
    @DisplayName("GDR-FORMS-21, GDR-NFR-3: the value of a marked field, and a key that is one, is in no result, no log"
            + " record and no commit message of a save that succeeds and of one the validation refuses")
    void markedValueLeaksNowhere(@Remote LocalRemote remote) throws Exception {
        DocumentTransitionsTest.seedMain(remote);
        var key = DocumentTransitionsTest.document();
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var target = StoreReferences.target(key);
        var author = TestPersons.caller("p-author");
        var saved = WORDS.next();
        var phoneOf = WORDS.next();
        var phone = WORDS.next();
        var refused = WORDS.next() + "x".repeat(40);
        var link = WORDS.next();
        var definition = DocumentTransitionsTest.defined(DocumentTransitionsTest.perDocument(),
                Objects.requireNonNull(FormSchema.parse("schemas/marked.schema.json", bytes(MARKED_SCHEMA)).value()),
                Workflow.defaultWorkflow(), Objects.requireNonNull(DocumentTemplate.parse(
                        "templates/plain.adoc.tpl", bytes("= {{title}}\n")).value()));
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                     new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
            var tooLong = fixture.perform(author, DocumentTransitionsTest.ATTESTATION, key, "submit",
                    List.of(new GitTreeEdit.Put(document, marked(refused, phoneOf, refused))));
            var noLink = fixture.perform(author, DocumentTransitionsTest.ATTESTATION, key, "submit",
                    List.of(new GitTreeEdit.Put(document, bytes("owner: " + saved + "\ncontact: " + link + "\n"))));
            var submitted = fixture.perform(author, DocumentTransitionsTest.ATTESTATION, key, "submit",
                    List.of(new GitTreeEdit.Put(document, marked(saved, phoneOf, phone))));

            List<String> texts = new ArrayList<>(logTexts());
            for (DocumentTransitions.Result result : List.of(tooLong, noLink, submitted)) {
                texts.add(result.toString());
                texts.add(String.valueOf(result.detail()));
            }
            try (var git = new Git(remote.repository())) {
                git.log().all().call().forEach(commit -> texts.add(commit.getFullMessage()));
            }
            var violations = assertInstanceOf(ValidationResult.Invalid.class, new SchemaValidator().validate(
                    definition.schema(), Map.of("owner", refused, "phones", Map.of(phoneOf, refused)))).violations();
            assertAll(
                    () -> assertEquals(FormsOutcome.INVALID, tooLong.outcome(), "refused by the schema"),
                    () -> assertEquals(FormsOutcome.INVALID, noLink.outcome(), "refused by the check of the links"),
                    () -> assertEquals(FormsOutcome.OK, submitted.outcome(), "saved"),
                    () -> assertTrue(DocumentTransitionsTest.files(remote.repository(), target).get(document)
                            .contains(saved), "the value is in the document"),
                    () -> assertEquals(Set.of("/owner", "/phones"),
                            violations.stream().map(Violation::pointer).collect(Collectors.toSet()),
                            "a violation names the marked field, and the map instead of its key"));
            for (String secret : List.of(saved, phoneOf, phone, refused, link)) {
                assertTrue(texts.stream().noneMatch(text -> text.contains(secret)),
                        () -> "a result, a log record or a commit message carries a value or a key of a marked field");
            }
        }
    }

    @Test
    @DisplayName("GDR-NFR-3: a refused transition is logged with the mechanism and the outcome only")
    void refusalLoggedByOutcome(@Remote LocalRemote remote) {
        DocumentTransitionsTest.seedMain(remote);
        DocumentKey key = DocumentTransitionsTest.document();
        var author = TestPersons.caller("p" + WORDS.next());
        try (var fixture = DocumentTransitionsTest.open(temp, remote,
                     DocumentTransitionsTest.perDocumentDefinition(Workflow.defaultWorkflow()),
                     new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE))) {
            fixture.perform(author, DocumentTransitionsTest.ATTESTATION, key, "approve", List.of());

            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                    "Did not perform a transition on the mechanism none: TRANSITION_REFUSED");
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO,
                    GitFormsLogMessages.INFO.TRANSITION_NOT_PERFORMED.resolveIdentifierString());
        }
    }
}
