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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.perDocumentDefinition;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.stored;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.mock;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The rights of a workflow (GDR-FORMS-5, ADR-0016) against a {@code git-testing} local remote: the application's
 * {@link AccessCheck} is asked for the right of a transition and of a stage operation, a resumed finalize included,
 * and for the right of the transition {@code save} of the current state when the call carries edits, before the {@link IdentityVerifier} and before
 * anything is written; only {@link AccessResult#GRANTED} lets the call go on, {@link AccessResult#DENIED} is
 * {@link FormsOutcome#ACCESS_DENIED}, {@link AccessResult#UNAVAILABLE} the passed-on
 * {@link StoreOutcome#UNAVAILABLE}, a check that returns {@code null} the passed-on {@link GitOutcome#FAILED}, and an
 * exception of the check propagates unchanged; a transition and an operation without a right ask nothing; and
 * a workflow that declares a right is refused without a check.
 * <p>
 * The workflows, the rights, the outcomes and the details are the contract and kept as literals; ULIDs are generated.
 */
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("DocumentTransitions, the access check (GDR-FORMS-5)")
class AccessCheckTest {

    private static final Caller AUTHOR = TestPersons.caller("p-author");

    /**
     * A workflow with rights: the transition {@code save} of {@code draft} needs {@code edit}, which every other call
     * needs too that changes the content there; {@code amend} needs the same right, {@code submit} and {@code approve}
     * each their own, and {@code edit} none. The transition {@code save} of {@code review} declares no right.
     */
    static final String RIGHTS = """
            start draft

            state draft
                link next save [noop] ()
                    mechanism save
                    right edit
                    do doc.perform
                        performed -> draft
                link next edit [noop] ()
                    mechanism intermediate-save
                    do doc.perform
                        performed -> draft
                link next amend [noop] ()
                    mechanism save
                    right edit
                    do doc.perform
                        performed -> draft
                link next submit [noop] ()
                    right submit
                    do doc.perform
                        performed -> review

            state review
                notify quality/reviewer
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review
                link next approve [noop] ()
                    right approve
                    do doc.perform
                        performed -> approved
                link next rework [noop] ()
                    right approve
                    do doc.perform
                        performed -> draft
                link next note [noop] ()
                    do doc.perform
                        performed -> review

            state approved terminal done success
                finalized
            """;

    @TempDir
    Path temp;

    /** A check that records every request and answers per right, {@link AccessResult#GRANTED} for a right not named. */
    static final class Recording implements AccessCheck {

        private final Map<String, AccessResult> decisions;
        final List<AccessRequest> requests = new ArrayList<>();
        private final List<String> order;

        Recording(Map<String, AccessResult> decisions) {
            this(decisions, new ArrayList<>());
        }

        Recording(Map<String, AccessResult> decisions, List<String> order) {
            this.decisions = decisions;
            this.order = order;
        }

        @Override
        public AccessResult check(AccessRequest request) {
            requests.add(request);
            order.add("access");
            return decisions.getOrDefault(request.right(), AccessResult.GRANTED);
        }

        List<String> rights() {
            return requests.stream().map(AccessRequest::right).toList();
        }
    }

    static TestWorkflow rights() {
        return TestWorkflow.of(RIGHTS);
    }

    private Fixture open(Path directory, LocalRemote remote, @Nullable IdentityVerifier verifier, AccessCheck check) {
        return DocumentTransitionsTest.openChecked(directory, remote, perDocumentDefinition(rights()),
                new TestSigning(Integer.MAX_VALUE), verifier, check);
    }

    private Fixture open(LocalRemote remote, AccessCheck check) {
        return open(temp, remote, DocumentTransitionsTest.VERIFY_EVERY, check);
    }

    /** A document in review on the remote, with {@code main} seeded; returns the commit of the working branch. */
    private static ObjectId inReview(LocalRemote remote, DocumentKey key) {
        var main = seedMain(remote);
        return commit(remote.repository(), StoreReferences.target(key),
                stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "review"), main);
    }

    /** The edits of a complete document: its fields and the fragment the template inserts. */
    private static List<GitTreeEdit> complete(DocumentKey key) {
        return List.of(new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE, data("First", "owner")),
                new GitTreeEdit.Put(directory(key) + "narrative/summary.adoc", bytes("A summary.\n")));
    }

    private static DocumentTransitions.Result.Performed performed(DocumentTransitions.Result result) {
        return assertInstanceOf(DocumentTransitions.Result.Performed.class, result,
                () -> "performed: " + result.outcome() + " " + result.detail());
    }

    /** Returns {@code null} where the signature forbids it, as a check that returns no result does. */
    private static <T> @Nullable T nullValue() {
        return null;
    }

    private static @Nullable ObjectId draft(Fixture fixture, DocumentKey key) {
        return tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key)));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a denied right of a transition is ACCESS_DENIED, before the verifier, nothing written")
    void deniedTransitionWritesNothing(@Remote LocalRemote remote) {
        var key = document();
        var working = inReview(remote, key);
        var main = tip(remote.repository(), StoreReferences.MAIN);
        var check = new Recording(Map.of("approve", AccessResult.DENIED));
        IdentityVerifier verifier = mock(IdentityVerifier.class);
        replay(verifier);
        try (var fixture = open(temp, remote, verifier, check)) {
            value(fixture.writer().fetch());

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());

            assertAll(
                    () -> assertEquals(new DocumentTransitions.Result.NotPerformed(FormsOutcome.ACCESS_DENIED,
                            "access: denied"), result, "the outcome and a detail without a right"),
                    () -> assertEquals(List.of(new AccessRequest("p-author", key, "approve")), check.requests,
                            "asked once, with the pseudonym, the key and the right of the transition"),
                    () -> verify(verifier),
                    () -> assertNull(draft(fixture, key), "no draft written"),
                    () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(key)),
                            "the working branch unchanged"),
                    () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                    "Did not perform a transition on the mechanism finalize: ACCESS_DENIED");
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a granted right lets the transition run, asked once and before the identity verifier")
    void grantedBeforeTheVerifier(@Remote LocalRemote remote) {
        var key = document();
        inReview(remote, key);
        List<String> order = new ArrayList<>();
        var check = new Recording(Map.of(), order);
        IdentityVerifier verifier = _ -> {
            order.add("identity");
            return VerificationResult.VERIFIED;
        };
        try (var fixture = open(temp, remote, verifier, check)) {
            value(fixture.writer().fetch());

            var finalized = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));

            assertAll(
                    () -> assertEquals(List.of("access", "identity"), order, "the access check, then the verifier"),
                    () -> assertEquals(List.of("approve"), check.rights(), "the right of the transition, once"),
                    () -> assertEquals(1, Objects.requireNonNull(finalized.version()).number(), "finalized as v1"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: UNAVAILABLE is the passed-on UNAVAILABLE, never ACCESS_DENIED; no result is FAILED")
    void unavailableAndNoResult(@Remote LocalRemote remote) throws Exception {
        var key = document();
        var working = inReview(remote, key);
        AccessCheck nothing = mock(AccessCheck.class);
        expect(nothing.check(anyObject(AccessRequest.class))).andReturn(nullValue());
        replay(nothing);
        DocumentTransitions.Result unavailable;
        DocumentTransitions.Result noResult;
        try (var fixture = open(remote, new Recording(Map.of("approve", AccessResult.UNAVAILABLE)))) {
            value(fixture.writer().fetch());
            unavailable = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
        }
        try (var fixture = open(Files.createDirectories(temp.resolve("second")), remote,
                     DocumentTransitionsTest.VERIFY_EVERY, nothing)) {
            value(fixture.writer().fetch());
            noResult = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
        }

        assertAll(
                () -> assertEquals(new DocumentTransitions.Result.NotPerformed(
                                new FormsResult.PassedOn(StoreOutcome.UNAVAILABLE), "access: the check could not decide"),
                        unavailable, "passed on, not a denial"),
                () -> assertEquals(new DocumentTransitions.Result.NotPerformed(
                        new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.FAILED)),
                        "access: check: no result"), noResult, "no result"),
                () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(key)), "nothing saved"),
                () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"),
                () -> verify(nothing));
    }

    @Test
    @DisplayName("GDR-FORMS-5: an exception of the check propagates unchanged, nothing written")
    void throwingCheckPropagates(@Remote LocalRemote remote) {
        var key = document();
        var working = inReview(remote, key);
        var failure = new IllegalStateException("check-message-" + key.id());
        AccessCheck throwing = mock(AccessCheck.class);
        expect(throwing.check(anyObject(AccessRequest.class))).andThrow(failure);
        replay(throwing);
        try (var fixture = open(remote, throwing)) {
            value(fixture.writer().fetch());

            List<GitTreeEdit> noEdits = List.of();

            var thrown = assertThrows(IllegalStateException.class,
                    () -> fixture.perform(AUTHOR, ATTESTATION, key, "approve", noEdits));

            assertAll(
                    () -> assertSame(failure, thrown, "the exception of the check, not a wrapper"),
                    () -> assertNull(draft(fixture, key), "no draft written"),
                    () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(key)),
                            "the working branch unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"),
                    () -> verify(throwing));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: the right of the transition save is asked for a call with edits only, and once for the same right")
    void rightOfSaveForEdits(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var check = new Recording(Map.of());
        try (var fixture = open(remote, check)) {
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "edit", complete(key)));
            var afterEdit = check.rights();
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "amend", complete(key)));
            var afterAmend = check.rights();
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of()));

            assertAll(
                    () -> assertEquals(List.of("edit"), afterEdit,
                            "a transition without a right, with edits: the right of the transition save"),
                    () -> assertEquals(List.of("edit", "edit"), afterAmend,
                            "the transition and the transition save declare the same right: asked once"),
                    () -> assertEquals(List.of("edit", "edit", "submit"), check.rights(),
                            "a transition without edits: its own right only"),
                    () -> assertTrue(check.requests.stream().allMatch(request -> request.key().equals(key)
                            && "p-author".equals(request.pseudonym())), "the pseudonym and the key in every request"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a denied right of the transition save refuses another call with edits, nothing written")
    void deniedRightOfSave(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var check = new Recording(Map.of("edit", AccessResult.DENIED));
        try (var fixture = open(remote, check)) {
            var edited = fixture.perform(AUTHOR, ATTESTATION, key, "edit", complete(key));
            var submitted = fixture.perform(AUTHOR, ATTESTATION, key, "submit", complete(key));

            var denied = new DocumentTransitions.Result.NotPerformed(FormsOutcome.ACCESS_DENIED,
                    "access: denied for changed content");
            assertAll(
                    () -> assertEquals(denied, edited, "an intermediate-save with edits"),
                    () -> assertEquals(denied, submitted, "a save with edits, whose own right is granted"),
                    () -> assertEquals(List.of("edit", "submit", "edit"), check.rights(),
                            "the right of the transition first, then the right of the transition save"),
                    () -> assertNull(draft(fixture, key), "no draft written"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "no working branch"),
                    () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a resumed finalize asks the right of its transition again, before the verifier")
    void resumedFinalizeAsksTheRight(@Remote LocalRemote remote) {
        var key = document();
        inReview(remote, key);
        var signing = new TestSigning(1);
        List<AccessResult> decisions = new ArrayList<>(List.of(AccessResult.GRANTED, AccessResult.DENIED,
                AccessResult.GRANTED));
        List<AccessRequest> requests = new ArrayList<>();
        AccessCheck check = request -> {
            requests.add(request);
            return decisions.removeFirst();
        };
        List<VerificationRequest> verified = new ArrayList<>();
        IdentityVerifier verifier = request -> {
            verified.add(request);
            return VerificationResult.VERIFIED;
        };
        try (var fixture = DocumentTransitionsTest.openChecked(temp, remote, perDocumentDefinition(rights()), signing,
                     verifier, check)) {
            value(fixture.writer().fetch());
            var first = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var saved = tip(remote.repository(), StoreReferences.target(key));
            signing.allowEvery();

            var refused = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var versionAfterRefusal = tip(remote.repository(), StoreReferences.version(key, 1));
            var resumed = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), first.outcome(),
                            "the first finalize refused by the signing key source after its save"),
                    () -> assertEquals(new DocumentTransitions.Result.NotPerformed(FormsOutcome.ACCESS_DENIED,
                            "access: denied"), refused, "the resumed finalize needs the right as well"),
                    () -> assertNull(versionAfterRefusal, "the denied resumption finalized nothing"),
                    () -> assertEquals(List.of("approve", "approve", "approve"),
                            requests.stream().map(AccessRequest::right).toList(), "once per perform"),
                    () -> assertEquals(2, verified.size(), "the verifier is not called after a denial"),
                    () -> assertEquals(saved, tip(remote.repository(), StoreReferences.target(key)),
                            "no second state write"),
                    () -> assertEquals(1, Objects.requireNonNull(resumed.version()).number(), "v1"));
        }
    }

    /** The stages of {@link StageOperationsTest} with a right on both operations of triage. */
    private static TestWorkflow stageRights() {
        return TestWorkflow.of(StageOperationsTest.TRANSITIONS, """
                stages:
                  - name: triage
                    part: triage
                    complete: { right: triage-complete }
                    reopen: { right: triage-reopen }
                  - { name: assessment, part: assessment, after: [triage] }
                  - { name: response, part: response, after: [assessment] }
                """);
    }

    @Test
    @DisplayName("GDR-FORMS-5: complete and reopen of a stage ask the right of the operation, a denial writes nothing")
    void stageOperationRights(@Remote LocalRemote remote) {
        var key = document();
        var working = StageOperationsTest.seed(remote, key, Map.of("relevant", true), null, null);
        List<AccessResult> decisions = new ArrayList<>(List.of(AccessResult.DENIED, AccessResult.GRANTED,
                AccessResult.GRANTED));
        List<AccessRequest> requests = new ArrayList<>();
        AccessCheck check = request -> {
            requests.add(request);
            return decisions.removeFirst();
        };
        try (var fixture = DocumentTransitionsTest.openChecked(temp, remote,
                     StageOperationsTest.definition(stageRights()), new TestSigning(Integer.MAX_VALUE), null, check)) {
            value(fixture.writer().fetch());

            var denied = fixture.transitions().complete(AUTHOR, ATTESTATION, key, "triage",
                    DocumentTransitions.Change.of(List.of(), "Complete triage"));
            var afterDenial = tip(remote.repository(), StoreReferences.target(key));
            var draftAfterDenial = draft(fixture, key);
            performed(fixture.transitions().complete(AUTHOR, ATTESTATION, key, "triage",
                    DocumentTransitions.Change.of(List.of(), "Complete triage")));
            performed(fixture.transitions().reopen(AUTHOR, ATTESTATION, key, "triage",
                    DocumentTransitions.Change.of(List.of(), "Reopen triage")));

            assertAll(
                    () -> assertEquals(new DocumentTransitions.Result.NotPerformed(FormsOutcome.ACCESS_DENIED,
                            "access: denied"), denied, "refused by the check"),
                    () -> assertEquals(working, afterDenial, "the working branch unchanged by the denial"),
                    () -> assertNull(draftAfterDenial, "no draft written by the denial"),
                    () -> assertEquals(List.of(new AccessRequest("p-author", key, "triage-complete"),
                                    new AccessRequest("p-author", key, "triage-complete"),
                                    new AccessRequest("p-author", key, "triage-reopen")), requests,
                            "the right of the operation, once per call"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a workflow that declares a right is refused without a check, one without is not")
    void missingCheckRefusedAtConstruction(@Remote LocalRemote remote) {
        seedMain(remote);
        var onTransition = TestWorkflow.of("""
                start draft

                state draft
                    link next submit [noop] ()
                        right submit
                        do doc.perform
                            performed -> review

                state review terminal done success
                """);
        try (var fixture = DocumentTransitionsTest.open(temp, remote,
                     perDocumentDefinition(TestWorkflow.defaults()), new TestSigning(Integer.MAX_VALUE))) {
            var definition = perDocumentDefinition(TestWorkflow.defaults());
            var links = DocumentTransitionsTest.links(temp, remote, definition.kind(), fixture.index());
            var writer = fixture.writer();
            var bareClone = fixture.bareClone();
            var transitionDefinition = perDocumentDefinition(onTransition);
            var stageDefinition = StageOperationsTest.definition(stageRights());

            var withoutCheck = assertThrows(IllegalArgumentException.class, () -> new DocumentTransitions(writer,
                    bareClone, transitionDefinition, links, TestPersons.DIRECTORY, null));
            var transition = assertThrows(IllegalArgumentException.class, () -> new DocumentTransitions(writer,
                    bareClone, transitionDefinition, links, TestPersons.DIRECTORY, null, null));
            var stage = assertThrows(IllegalArgumentException.class, () -> new DocumentTransitions(writer, bareClone,
                    stageDefinition, links, TestPersons.DIRECTORY, null, null));

            assertAll(
                    () -> assertEquals(transition.getMessage(), withoutCheck.getMessage(),
                            "the constructor without a check refuses as well"),
                    () -> assertEquals("access: the transition submit declares a right and no access check was passed",
                            transition.getMessage(), "the transition is named"),
                    () -> assertEquals("access: the stage triage declares a right and no access check was passed",
                            stage.getMessage(), "the stage is named"),
                    () -> assertEquals(Optional.empty(), DocumentTransitions.undecidedRight(
                            DocumentUnits.defaultUnits(), StageSet.defaultStages()), "the default workflow declares no right and needs no check"));
        }
    }
}
