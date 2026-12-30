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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.ATTESTATION_LINE;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.bytes;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.commit;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.perDocumentDefinition;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.state;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.stored;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.storedWith;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.mock;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Trailer;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The identity verification of a transition (GDR-FORMS-7, ADR-0009) against a {@code git-testing} local remote: the
 * application's {@link IdentityVerifier} is called exactly once per perform of a transition that requires it, a
 * resumed finalize included, before anything is written and, for a resumed finalize, before the fetch of the writer, so a
 * refusal ends a resumable finalize the same way whether its finalize is complete or not, and never for one that does
 * not; only
 * {@link VerificationResult#VERIFIED} lets the transition run, {@link VerificationResult#NOT_VERIFIED} is
 * {@link FormsOutcome#IDENTITY_NOT_VERIFIED}, {@link VerificationResult#UNAVAILABLE} the passed-on
 * {@link StoreOutcome#UNAVAILABLE}, and a verifier that returns {@code null} the passed-on {@link GitOutcome#FAILED};
 * an exception of the verifier, a {@link RuntimeException}, an {@link Error} or a {@link VirtualMachineError}, propagates
 * unchanged with nothing written; a workflow that requires
 * verification is refused without a verifier; the verifier sees the transition and the key, so it can decide a
 * four-eyes rule; and the save and version commits of a verified transition carry the trailer
 * {@code Identity-Verification: performed}, those of a verified stage operation, of the rewrite of a stale output and of
 * a resumed finalize included, those of an unverified one do not, and the version commit carries
 * {@code Source-Commit} with the finalized save last.
 * <p>
 * A verifier that gives one fixed answer, or throws one fixed exception, is an EasyMock double that expects the number
 * of calls of its case and is verified; {@link Recording} stays where the test observes the clone and the remote at
 * the call, and a verifier that decides on the request or changes its answer stays a lambda.
 * <p>
 * The workflows, the outcomes and the trailer are the contract and kept as literals; ULIDs are generated.
 */
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("DocumentTransitions, the identity verification (GDR-FORMS-7)")
class IdentityVerificationTest {

    /** The trailer of a verified save or version commit (GDR-STORE-13). */
    private static final String EVIDENCE = "Identity-Verification: performed";

    /** The start of the trailer of a version commit naming its finalized source commit (GDR-STORE-13). */
    private static final String SOURCE_COMMIT = "Source-Commit: ";

    private static final Caller AUTHOR = TestPersons.caller("p-author");

    @TempDir
    Path temp;

    /** A verifier that records every request, what was written when it was called, and returns a fixed decision. */
    private static final class Recording implements IdentityVerifier {

        private final VerificationResult decision;
        private final List<VerificationRequest> requests = new ArrayList<>();
        private final List<Optional<ObjectId>> draftsAtCall = new ArrayList<>();
        private final List<Optional<ObjectId>> targetsAtCall = new ArrayList<>();
        private @Nullable Fixture fixture;
        private @Nullable LocalRemote remote;

        Recording(VerificationResult decision) {
            this.decision = decision;
        }

        /** Lets the verifier look at the clone and the remote when it is called. */
        void observe(Fixture observed, LocalRemote observedRemote) {
            this.fixture = observed;
            this.remote = observedRemote;
        }

        @Override
        public VerificationResult verifyIdentity(VerificationRequest request) {
            requests.add(request);
            if (fixture != null && remote != null) {
                draftsAtCall.add(Optional.ofNullable(tip(fixture.bareClone(),
                        value(StoreReferences.draft(request.pseudonym(), request.key())))));
                targetsAtCall.add(Optional.ofNullable(tip(remote.repository(), StoreReferences.target(request.key()))));
            }
            return decision;
        }
    }

    /** A verifier that answers {@code decision} on exactly {@code calls} calls, at least one; verify it at the end. */
    private static IdentityVerifier answering(VerificationResult decision, int calls) {
        IdentityVerifier verifier = mock(IdentityVerifier.class);
        expect(verifier.verifyIdentity(anyObject(VerificationRequest.class))).andReturn(decision).times(calls);
        replay(verifier);
        return verifier;
    }

    /** A verifier that expects no call: a call fails the transition with the double's error; verify it at the end. */
    private static IdentityVerifier neverCalled() {
        IdentityVerifier verifier = mock(IdentityVerifier.class);
        replay(verifier);
        return verifier;
    }

    private Fixture open(LocalRemote remote, @Nullable IdentityVerifier verifier) {
        return DocumentTransitionsTest.open(temp, remote, perDocumentDefinition(TestWorkflow.defaults()),
                new TestSigning(Integer.MAX_VALUE), verifier);
    }

    /** A document in review on the remote, with {@code main} seeded; returns the commit of the working branch. */
    private static ObjectId inReview(LocalRemote remote, DocumentKey key) {
        var main = seedMain(remote);
        return commit(remote.repository(), StoreReferences.target(key),
                stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "review"), main);
    }

    private static DocumentTransitions.Result.Performed performed(DocumentTransitions.Result result) {
        return assertInstanceOf(DocumentTransitions.Result.Performed.class, result,
                () -> "performed: " + result.outcome() + " " + result.detail());
    }

    /** Returns {@code null} where the signature forbids it, as a verifier that returns no result does. */
    private static <T> @Nullable T nullValue() {
        return null;
    }

    /** The full message of a commit. */
    private static String message(Repository repository, @Nullable ObjectId commit) {
        try (RevWalk walk = new RevWalk(repository)) {
            return walk.parseCommit(Objects.requireNonNull(commit, "a commit")).getFullMessage();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-7: the verifier is called once, before any write, and its refusal writes nothing")
    void calledOnceBeforeAnyWrite(@Remote LocalRemote remote) {
        var key = document();
        var working = inReview(remote, key);
        var main = tip(remote.repository(), StoreReferences.MAIN);
        var verifier = new Recording(VerificationResult.NOT_VERIFIED);
        try (var fixture = open(remote, verifier)) {
            verifier.observe(fixture, remote);
            value(fixture.writer().fetch());

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());

            assertAll(
                    () -> assertEquals(new DocumentTransitions.Result.NotPerformed(FormsOutcome.IDENTITY_NOT_VERIFIED,
                            "identity: not verified"), result, "the outcome and a detail without a value"),
                    () -> assertEquals(1, verifier.requests.size(), "called exactly once"),
                    () -> assertEquals(List.of(Optional.empty()), verifier.draftsAtCall, "no draft at the call"),
                    () -> assertEquals(List.of(Optional.of(working)), verifier.targetsAtCall,
                            "the working branch untouched at the call"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key))),
                            "no draft written"),
                    () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(key)),
                            "the working branch unchanged"),
                    () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-7: a verified finalize is called once, before any write, and performed")
    void verifiedFinalizeIsPerformed(@Remote LocalRemote remote) {
        var key = document();
        var working = inReview(remote, key);
        var verifier = new Recording(VerificationResult.VERIFIED);
        try (var fixture = open(remote, verifier)) {
            verifier.observe(fixture, remote);
            value(fixture.writer().fetch());

            var finalized = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));

            assertAll(
                    () -> assertEquals(1, verifier.requests.size(), "called exactly once"),
                    () -> assertEquals(List.of(Optional.empty()), verifier.draftsAtCall, "no draft at the call"),
                    () -> assertEquals(List.of(Optional.of(working)), verifier.targetsAtCall,
                            "the working branch untouched at the call"),
                    () -> assertEquals(1, Objects.requireNonNull(finalized.version()).number(), "finalized as v1"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-7: a resumed finalize calls the verifier again, once, and is refused by a refusal")
    void resumedFinalizeIsVerified(@Remote LocalRemote remote) {
        var key = document();
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        inReview(remote, key);
        var signing = new TestSigning(1);
        List<VerificationRequest> requests = new ArrayList<>();
        List<VerificationResult> decisions = new ArrayList<>(List.of(VerificationResult.VERIFIED,
                VerificationResult.NOT_VERIFIED, VerificationResult.VERIFIED));
        IdentityVerifier verifier = request -> {
            requests.add(request);
            return decisions.removeFirst();
        };
        try (var fixture = DocumentTransitionsTest.open(temp, remote, perDocumentDefinition(TestWorkflow.defaults()),
                     signing, verifier)) {
            value(fixture.writer().fetch());
            var first = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var saved = tip(remote.repository(), StoreReferences.target(key));
            signing.allowEvery();

            var refused = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var resumed = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), first.outcome(),
                            "the first finalize refused by the signing key source after its save"),
                    () -> assertEquals(FormsOutcome.IDENTITY_NOT_VERIFIED, refused.outcome(),
                            "the resumed finalize is verified as well"),
                    () -> assertEquals(3, requests.size(), "once per perform"),
                    () -> assertTrue(requests.stream().allMatch(request -> "approve".equals(request.transition()
                            .id())), "the resumed transition"),
                    () -> assertEquals(saved, tip(remote.repository(), StoreReferences.target(key)),
                            "no second state write"),
                    () -> assertEquals("approved", state(remote.repository(), StoreReferences.MAIN, document),
                            "the saved state finalized by the verified resumption"),
                    () -> assertEquals(1, Objects.requireNonNull(resumed.version()).number(), "v1"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-7: a refused resumable finalize fetches nothing, the same whether its finalize is complete or not")
    void refusedResumableFinalizeFetchesNothing(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var incomplete = document();
        var complete = document();
        commit(remote.repository(), StoreReferences.target(incomplete),
                stored(directory(incomplete) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "review"), main);
        commit(remote.repository(), StoreReferences.target(complete),
                stored(directory(complete) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "review"), main);
        var operations = new ScriptedOperations().fail(ScriptedOperations.Call.PUSH_MAIN, GitOutcome.REJECTED, 1);
        var decision = new AtomicReference<>(VerificationResult.VERIFIED);
        List<VerificationRequest> requests = new ArrayList<>();
        IdentityVerifier verifier = request -> {
            requests.add(request);
            return decision.get();
        };
        try (var fixture = DocumentTransitionsTest.open(temp, remote, perDocumentDefinition(TestWorkflow.defaults()),
                     new TestSigning(Integer.MAX_VALUE), verifier, operations)) {
            value(fixture.writer().fetch());
            var failed = fixture.perform(AUTHOR, ATTESTATION, incomplete, "approve", List.of());
            performed(fixture.perform(AUTHOR, ATTESTATION, complete, "approve", List.of()));
            decision.set(VerificationResult.NOT_VERIFIED);
            requests.clear();
            var mainBefore = tip(remote.repository(), StoreReferences.MAIN);
            int fetchesBefore = operations.fetches();

            var refusedIncomplete = fixture.perform(AUTHOR, ATTESTATION, incomplete, "approve", List.of());
            var refusedComplete = fixture.perform(AUTHOR, ATTESTATION, complete, "approve", List.of());

            var notVerified = new DocumentTransitions.Result.NotPerformed(FormsOutcome.IDENTITY_NOT_VERIFIED,
                    "identity: not verified");
            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.REJECTED)),
                            failed.outcome(), "the first finalize of one document failed after its save"),
                    () -> assertEquals(notVerified, refusedIncomplete, "an incomplete finalize is refused"),
                    () -> assertEquals(notVerified, refusedComplete, "a complete finalize is refused the same way"),
                    () -> assertEquals(fetchesBefore, operations.fetches(), "no fetch before the refusal"),
                    () -> assertEquals(2, requests.size(), "the verifier called once per perform"),
                    () -> assertEquals(mainBefore, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(incomplete, 1)),
                            "the incomplete finalize stays without its version"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(complete, 2)), "no v2"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-7: the verifier is never called for a transition that does not require verification")
    void notCalledWithoutRequirement(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var verifier = neverCalled();
        try (var fixture = open(remote, verifier)) {
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "edit", List.of(
                    new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE, data("First", "owner")),
                    new GitTreeEdit.Put(directory(key) + "narrative/summary.adoc", bytes("A summary.\n")))));
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of()));
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "rework", List.of()));

            verify(verifier);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-7: UNAVAILABLE is the passed-on UNAVAILABLE, never IDENTITY_NOT_VERIFIED, nothing written")
    void unavailableIsNotNotVerified(@Remote LocalRemote remote) {
        var key = document();
        var working = inReview(remote, key);
        var verifier = answering(VerificationResult.UNAVAILABLE, 1);
        try (var fixture = open(remote, verifier)) {
            value(fixture.writer().fetch());

            var result = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());

            assertAll(
                    () -> assertEquals(new DocumentTransitions.Result.NotPerformed(
                            new FormsResult.PassedOn(StoreOutcome.UNAVAILABLE),
                            "identity: the verifier could not decide"), result, "passed on"),
                    () -> assertNotEquals(FormsOutcome.IDENTITY_NOT_VERIFIED, result.outcome(), "not a refusal"),
                    () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(key)),
                            "the working branch unchanged"),
                    () -> verify(verifier));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-7: a verifier's exception propagates unchanged, on a changed and an unchanged save, "
            + "nothing written")
    void throwingVerifierPropagates(@Remote LocalRemote remote) throws Exception {
        var key = document();
        var selfLoop = document();
        var working = inReview(remote, key);
        var selfLoopTip = commit(remote.repository(), StoreReferences.target(selfLoop),
                stored(directory(selfLoop) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "approved"),
                Objects.requireNonNull(tip(remote.repository(), StoreReferences.MAIN)));
        var secret = "verifier-message-" + key.id();
        var runtimeFailure = new IllegalStateException(secret);
        var errorFailure = new AssertionError(secret);
        IdentityVerifier runtime = mock(IdentityVerifier.class);
        expect(runtime.verifyIdentity(anyObject(VerificationRequest.class))).andThrow(runtimeFailure);
        IdentityVerifier error = mock(IdentityVerifier.class);
        expect(error.verifyIdentity(anyObject(VerificationRequest.class))).andThrow(errorFailure);
        replay(runtime, error);
        IllegalStateException changed;
        AssertionError unchanged;
        try (var fixture = DocumentTransitionsTest.open(temp, remote,
                     perDocumentDefinition(DocumentTransitionsTest.selfLoopWorkflow()), new TestSigning(Integer.MAX_VALUE),
                     runtime)) {
            value(fixture.writer().fetch());
            changed = assertThrows(IllegalStateException.class,
                    () -> fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()), "a RuntimeException");
            assertNull(tip(fixture.bareClone(), value(StoreReferences.draft(TestPersons.pseudonymOf(AUTHOR), key))),
                    "no draft written before the verifier");
        }
        Path second = Files.createDirectories(temp.resolve("second"));
        try (var fixture = DocumentTransitionsTest.open(second, remote,
                     perDocumentDefinition(DocumentTransitionsTest.selfLoopWorkflow()), new TestSigning(Integer.MAX_VALUE),
                     error)) {
            value(fixture.writer().fetch());
            unchanged = assertThrows(AssertionError.class,
                    () -> fixture.perform(AUTHOR, ATTESTATION, selfLoop, "republish", List.of()), "an Error");
        }

        assertAll(
                () -> assertSame(runtimeFailure, changed, "the verifier's RuntimeException, not a wrapper"),
                () -> assertSame(errorFailure, unchanged, "the verifier's Error, not a wrapper"),
                () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(key)), "nothing saved"),
                () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "nothing finalized"),
                () -> assertEquals(selfLoopTip, tip(remote.repository(), StoreReferences.target(selfLoop)),
                        "the unchanged save wrote nothing"),
                () -> assertNull(tip(remote.repository(), StoreReferences.version(selfLoop, 1)),
                        "nothing finalized"),
                () -> verify(runtime, error));
    }

    @Test
    @DisplayName("GDR-FORMS-7: a verifier that returns no result ends FAILED; a VirtualMachineError propagates")
    void noResultAndVirtualMachineError(@Remote LocalRemote remote) throws Exception {
        var key = document();
        var working = inReview(remote, key);
        IdentityVerifier nothing = mock(IdentityVerifier.class);
        expect(nothing.verifyIdentity(anyObject(VerificationRequest.class))).andReturn(nullValue());
        IdentityVerifier exhausted = mock(IdentityVerifier.class);
        expect(exhausted.verifyIdentity(anyObject(VerificationRequest.class)))
                .andThrow(new OutOfMemoryError("verifier"));
        replay(nothing, exhausted);
        DocumentTransitions.Result noResult;
        try (var fixture = open(remote, nothing)) {
            value(fixture.writer().fetch());
            noResult = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
        }
        Path second = Files.createDirectories(temp.resolve("second"));
        try (var fixture = DocumentTransitionsTest.open(second, remote,
                     perDocumentDefinition(TestWorkflow.defaults()), new TestSigning(Integer.MAX_VALUE), exhausted)) {
            value(fixture.writer().fetch());

            assertThrows(OutOfMemoryError.class,
                    () -> fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()), "propagated");
        }

        assertAll(
                () -> assertEquals(new DocumentTransitions.Result.NotPerformed(
                        new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.FAILED)),
                        "identity: verifier: no result"), noResult, "no result"),
                () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(key)), "nothing saved"),
                () -> verify(nothing, exhausted));
    }

    @Test
    @DisplayName("GDR-FORMS-7: a workflow that requires verification is refused without a verifier, one without is not")
    void missingVerifierRefusedAtConstruction(@Remote LocalRemote remote) {
        seedMain(remote);
        var withoutVerification = TestWorkflow.of("""
                start draft

                state draft
                    link next submit [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> review

                state review
                    link next close [noop] ()
                        mechanism finalize
                        step-up no
                        do doc.perform
                            performed -> review
                """);

        try (var fixture = open(remote, DocumentTransitionsTest.VERIFY_EVERY)) {
            var defaultDefinition = perDocumentDefinition(TestWorkflow.defaults());
            var plainDefinition = perDocumentDefinition(withoutVerification);
            var links = DocumentTransitionsTest.links(temp, remote, defaultDefinition.kind(), fixture.index());

            var writer = fixture.writer();
            var bareClone = fixture.bareClone();
            var refused = assertThrows(IllegalArgumentException.class, () -> new DocumentTransitions(
                    writer, bareClone, defaultDefinition, links, TestPersons.DIRECTORY, null));
            var plain = new DocumentTransitions(writer, bareClone, plainDefinition, links, TestPersons.DIRECTORY, null);
            var submitted = plain.perform(AUTHOR, ATTESTATION, document(), "submit", DocumentTransitions.Change.of(
                    List.of(), "Submit"));

            assertAll(
                    () -> assertEquals("verifier: the transition approve requires identity verification and no "
                            + "verifier was passed", refused.getMessage(), "the transition is named"),
                    () -> assertNotEquals(FormsOutcome.IDENTITY_NOT_VERIFIED, submitted.outcome(),
                            "a workflow without verification runs without a verifier"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-7: the verifier sees the transition and the key, so it decides a four-eyes rule")
    void fourEyes(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var reviewer = TestPersons.caller("p-reviewer");
        List<VerificationRequest> requests = new ArrayList<>();
        IdentityVerifier approverIsNotAuthor = request -> {
            requests.add(request);
            return TestPersons.pseudonymOf(AUTHOR).equals(request.pseudonym()) ? VerificationResult.NOT_VERIFIED
                    : VerificationResult.VERIFIED;
        };
        try (var fixture = open(remote, approverIsNotAuthor)) {
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "edit", List.of(
                    new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE, data("First", "owner")),
                    new GitTreeEdit.Put(directory(key) + "narrative/summary.adoc", bytes("A summary.\n")))));
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of()));

            var byAuthor = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var byReviewer = fixture.perform(reviewer, ATTESTATION, key, "approve", List.of());

            var expected = new Transition("approve", "review", "approved", Mechanism.FINALIZE, true, null);
            assertAll(
                    () -> assertEquals(FormsOutcome.IDENTITY_NOT_VERIFIED, byAuthor.outcome(), "the author refused"),
                    () -> performed(byReviewer),
                    () -> assertEquals(List.of(new VerificationRequest(ATTESTATION, "p-author", key, expected, null),
                                    new VerificationRequest(ATTESTATION, "p-reviewer", key, expected, null)), requests,
                            "the attestation, the pseudonym, the key, the transition and no stage"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-7: a stage operation that requires verification calls the verifier once, before any write")
    void stageOperationIsVerified(@Remote LocalRemote remote) {
        var key = document();
        var working = StageOperationsTest.seed(remote, key, Map.of("relevant", true), null, null);
        var verifier = new Recording(VerificationResult.NOT_VERIFIED);
        try (var fixture = DocumentTransitionsTest.open(temp, remote, StageOperationsTest.definition(true),
                     new TestSigning(Integer.MAX_VALUE), verifier)) {
            verifier.observe(fixture, remote);
            value(fixture.writer().fetch());

            var result = fixture.transitions().complete(AUTHOR, ATTESTATION, key, "triage",
                    DocumentTransitions.Change.of(List.of(), "Complete triage"));

            var selfLoop = new Transition("complete", "draft", "draft", Mechanism.SAVE, true, null);
            assertAll(
                    () -> assertEquals(new DocumentTransitions.Result.NotPerformed(FormsOutcome.IDENTITY_NOT_VERIFIED,
                            "identity: not verified"), result, "refused by the verifier"),
                    () -> assertEquals(List.of(new VerificationRequest(ATTESTATION, "p-author", key, selfLoop,
                            "triage")), verifier.requests, "once, the self-loop on save named complete, the stage"),
                    () -> assertEquals(List.of(Optional.empty()), verifier.draftsAtCall, "no draft at the call"),
                    () -> assertEquals(List.of(Optional.of(working)), verifier.targetsAtCall,
                            "the working branch untouched at the call"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key))),
                            "no draft written"),
                    () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(key)),
                            "the working branch unchanged"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-7: a stage operation without the declaration never calls the verifier; a declared one needs one")
    void stageOperationWithoutDeclaration(@Remote LocalRemote remote) {
        var key = document();
        StageOperationsTest.seed(remote, key, StageOperationsTest.completed(Map.of("relevant", true)), null, null);
        var verifier = neverCalled();
        var definition = StageOperationsTest.definition(true);
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition, new TestSigning(Integer.MAX_VALUE),
                     verifier)) {
            value(fixture.writer().fetch());

            var reopened = fixture.transitions().reopen(AUTHOR, ATTESTATION, key, "triage",
                    DocumentTransitions.Change.of(List.of(), "Reopen triage"));
            var links = DocumentTransitionsTest.links(temp, remote, definition.kind(), fixture.index());
            var writer = fixture.writer();
            var bareClone = fixture.bareClone();
            var refused = assertThrows(IllegalArgumentException.class,
                    () -> new DocumentTransitions(writer, bareClone, definition, links, TestPersons.DIRECTORY, null));

            assertAll(
                    () -> performed(reopened),
                    () -> verify(verifier),
                    () -> assertEquals("verifier: the stage triage requires identity verification and no verifier "
                            + "was passed", refused.getMessage(), "the stage is named"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-7: the save and version commits of a verified transition carry the evidence trailer")
    void evidenceTrailer(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var verifier = answering(VerificationResult.VERIFIED, 1);
        try (var fixture = open(remote, verifier)) {
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "edit", List.of(
                    new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE, data("First", "owner")),
                    new GitTreeEdit.Put(directory(key) + "narrative/summary.adoc", bytes("A summary.\n")))));
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of()));
            var submitted = message(remote.repository(), tip(remote.repository(), target));

            var finalized = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));
            var approvedTip = Objects.requireNonNull(tip(remote.repository(), target), "the approve save");
            var approvedSave = message(remote.repository(), approvedTip);
            var versionCommit = ObjectId.fromString(finalized.commitId());
            var versionMessage = message(remote.repository(), versionCommit);

            assertAll(
                    () -> assertTrue(submitted.contains(ATTESTATION_LINE), "the attestation of the save"),
                    () -> assertFalse(submitted.contains(EVIDENCE), "an unverified save carries no evidence"),
                    () -> assertTrue(approvedSave.endsWith(ATTESTATION_LINE + "\n" + EVIDENCE + "\n"),
                            "the evidence last after the attestation of the verified save"),
                    () -> assertFalse(approvedSave.contains(SOURCE_COMMIT), "a save carries no Source-Commit"),
                    () -> assertTrue(versionMessage.endsWith(ATTESTATION_LINE + "\n" + EVIDENCE + "\n" + SOURCE_COMMIT
                                    + approvedTip.name() + "\n"),
                            "the evidence after the attestation of the verified finalize, then the finalized save"),
                    () -> assertEquals(versionCommit, tip(remote.repository(), StoreReferences.version(key, 1)),
                            "the version reference names the version commit"),
                    () -> verify(verifier));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-7: the save of a verified stage operation carries the evidence trailer")
    void stageOperationVerifiedCarriesEvidence(@Remote LocalRemote remote) {
        var key = document();
        var working = StageOperationsTest.seed(remote, key, Map.of("relevant", true), null, null);
        var verifier = answering(VerificationResult.VERIFIED, 1);
        try (var fixture = DocumentTransitionsTest.open(temp, remote, StageOperationsTest.definition(true),
                     new TestSigning(Integer.MAX_VALUE), verifier)) {
            value(fixture.writer().fetch());

            var completed = performed(fixture.transitions().complete(AUTHOR, ATTESTATION, key, "triage",
                    DocumentTransitions.Change.of(List.of(), "Complete triage")));

            var saved = Objects.requireNonNull(tip(remote.repository(), StoreReferences.target(key)), "the save");
            var savedMessage = message(remote.repository(), saved);
            assertAll(
                    () -> verify(verifier),
                    () -> assertNotEquals(working, saved, "the operation saved"),
                    () -> assertEquals(saved.name(), completed.commitId(), "the save commit is the result"),
                    () -> assertTrue(savedMessage.endsWith(ATTESTATION_LINE + "\n" + EVIDENCE + "\n"),
                            "the evidence last after the attestation of the verified operation"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-7: the save that rewrites a stale output of a verified transition carries the evidence trailer")
    void staleOutputRewriteCarriesEvidence(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var stale = commit(remote.repository(), target,
                storedWith(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "approved",
                        Map.of(directory(key) + "narrative/summary.adoc", bytes("A summary.\n"),
                                directory(key) + DocumentLayout.OUTPUT_FILE, bytes("stale\n"))),
                main);
        var verifier = answering(VerificationResult.VERIFIED, 1);
        try (var fixture = DocumentTransitionsTest.open(temp, remote,
                     perDocumentDefinition(DocumentTransitionsTest.selfLoopWorkflow()), new TestSigning(Integer.MAX_VALUE),
                     verifier)) {
            value(fixture.writer().fetch());

            var republished = performed(fixture.perform(AUTHOR, ATTESTATION, key, "republish", List.of()));

            var rewritten = Objects.requireNonNull(tip(remote.repository(), target), "the rewrite");
            var rewriteMessage = message(remote.repository(), rewritten);
            var versionMessage = message(remote.repository(), ObjectId.fromString(republished.commitId()));
            assertAll(
                    () -> verify(verifier),
                    () -> assertNotEquals(stale, rewritten, "the stale output rewritten by a second save"),
                    () -> assertTrue(rewriteMessage.endsWith(ATTESTATION_LINE + "\n" + EVIDENCE + "\n"),
                            "the rewrite save carries the evidence after the attestation"),
                    () -> assertTrue(versionMessage.contains(ATTESTATION_LINE + "\n" + EVIDENCE + "\n"),
                            "the version commit of the rewrite carries it as well"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-7: the version commit of a resumed verified finalize carries the evidence trailer")
    void resumedFinalizeCarriesEvidence(@Remote LocalRemote remote) {
        var key = document();
        inReview(remote, key);
        var signing = new TestSigning(1);
        var verifier = answering(VerificationResult.VERIFIED, 2);
        try (var fixture = DocumentTransitionsTest.open(temp, remote, perDocumentDefinition(TestWorkflow.defaults()),
                     signing, verifier)) {
            value(fixture.writer().fetch());
            var first = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            signing.allowEvery();

            var resumed = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));

            var versionMessage = message(remote.repository(), ObjectId.fromString(resumed.commitId()));
            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), first.outcome(),
                            "the first finalize refused by the signing key source after its save"),
                    () -> verify(verifier),
                    () -> assertEquals(1, Objects.requireNonNull(resumed.version()).number(), "the resumption is v1"),
                    () -> assertTrue(versionMessage.contains(ATTESTATION_LINE + "\n" + EVIDENCE + "\n"),
                            "the resumed version commit carries the evidence after the attestation"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-7: an attestation the caller marked verified carries no evidence on a transition without verification")
    void preMarkedAttestationCarriesNoEvidence(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var verifier = neverCalled();
        try (var fixture = open(remote, verifier)) {
            var marked = Attestation.verified(ATTESTATION);
            performed(fixture.perform(AUTHOR, marked, key, "edit", List.of(
                    new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE, data("First", "owner")),
                    new GitTreeEdit.Put(directory(key) + "narrative/summary.adoc", bytes("A summary.\n")))));

            performed(fixture.perform(AUTHOR, marked, key, "submit", List.of()));

            var submitted = message(remote.repository(), tip(remote.repository(), StoreReferences.target(key)));
            assertAll(
                    () -> verify(verifier),
                    () -> assertTrue(submitted.contains(ATTESTATION_LINE), "the trailers of the attestation"),
                    () -> assertFalse(submitted.contains(EVIDENCE),
                            "no evidence: only a verification of the transition marks the commits"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-7: a malformed attestation is MALFORMED before the verifier is called, nothing written")
    void malformedAttestationRefusedBeforeVerifier(@Remote LocalRemote remote) {
        var key = document();
        var working = inReview(remote, key);
        var verifier = neverCalled();
        List<Trailer> trailers = new ArrayList<>(ATTESTATION.trailers());
        trailers.add(nullValue());
        Attestation malformed = () -> trailers;
        try (var fixture = open(remote, verifier)) {
            value(fixture.writer().fetch());

            var result = fixture.perform(AUTHOR, malformed, key, "approve", List.of());

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), result.outcome(),
                            "the passed-on MALFORMED"),
                    () -> assertEquals(Optional.of("attestation: trailer " + trailers.size() + ": missing"),
                            result.detail(),
                            "the position and the rule, no value"),
                    () -> verify(verifier),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key))),
                            "no draft written"),
                    () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(key)),
                            "the working branch unchanged"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-7: an attestation that returns no trailers is MALFORMED before the verifier is called")
    void attestationWithoutTrailersRefused(@Remote LocalRemote remote) {
        var key = document();
        var working = inReview(remote, key);
        var verifier = neverCalled();
        Attestation withoutTrailers = () -> null;
        try (var fixture = open(remote, verifier)) {
            value(fixture.writer().fetch());

            var result = fixture.perform(AUTHOR, withoutTrailers, key, "approve", List.of());

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), result.outcome(),
                            "the passed-on MALFORMED"),
                    () -> assertEquals(Optional.of("attestation: no trailers"), result.detail(), "the rule"),
                    () -> verify(verifier),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key))),
                            "no draft written"),
                    () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(key)),
                            "the working branch unchanged"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-7, GDR-STORE-19: an identity that changes while the verifier runs ends the transition, nothing written")
    void identityChangedWhileVerifyingWritesNothing(@Remote LocalRemote remote) {
        var key = document();
        var working = inReview(remote, key);
        var main = tip(remote.repository(), StoreReferences.MAIN);
        var caller = TestPersons.caller("p-verified");
        var other = "p-bound-meanwhile";
        // the verifier verifies the user resolved first and the directory binds the pair to another pseudonym before
        // the transition writes, so the verified identity, the draft owner and the commit author would differ
        IdentityVerifier verifier = request -> {
            TestPersons.switchAfter(caller, 0, other);
            return VerificationResult.VERIFIED;
        };
        try (var fixture = open(remote, verifier)) {
            value(fixture.writer().fetch());

            var result = fixture.perform(caller, ATTESTATION, key, "approve", List.of());

            assertAll(
                    () -> assertEquals(new DocumentTransitions.Result.NotPerformed(new FormsResult.PassedOn(
                                    new StoreResult.PassedOn(GitOutcome.CONFLICT)), Caller.IDENTITY_CHANGED), result,
                            "the store's identity conflict, passed on"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-verified", key))),
                            "no draft under the verified pseudonym"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft(other, key))),
                            "no draft under the pseudonym the directory answers now"),
                    () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(key)),
                            "the working branch unchanged"),
                    () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"));
        } finally {
            TestPersons.forget(caller);
        }
    }
}
