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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.forms.AccessCheckTest.Recording;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.ObjectId;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

/**
 * The offer (GDR-FORMS-5, ADR-0019) against a {@code git-testing} local remote: {@link DocumentTransitions#possible}
 * answers, for a document and a user, the transitions the engine offers in the current state, each with its id, the
 * state it enters, its right, whether it requires identity verification, whether it finalizes, whether the user may
 * perform it and the reason when not, and whether the user may change the content, which follows from the transition
 * {@code save}; the {@link AccessCheck} is asked once per distinct right, a denied right and a check that cannot
 * decide are no refusal of the query, the call agrees with the offer, and nothing is written.
 * <p>
 * The workflows, the rights, the reasons and the outcomes are the contract and kept as literals; ULIDs are generated.
 */
@EnableGeneratorController
@DisplayName("DocumentTransitions, the offer (GDR-FORMS-5, ADR-0019)")
class PossibleTransitionsTest {

    private static final Caller AUTHOR = TestPersons.caller("p-author");

    private static final PossibleTransitions.Granted YES = PossibleTransitions.Granted.YES;

    private static final PossibleTransitions.Granted NO = PossibleTransitions.Granted.NO;

    private static final PossibleTransitions.Granted UNKNOWN = PossibleTransitions.Granted.UNKNOWN;

    /**
     * A unit whose state {@code review} has a transition for each answer of the offer: three rights, and a
     * transition without one.
     */
    private static final String OFFER = """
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
                link next submit [noop] ()
                    right submit
                    do doc.perform
                        performed -> review

            state review
                link next save [noop] ()
                    mechanism save
                    right amend
                    do doc.perform
                        performed -> review
                link next approve [noop] ()
                    step-up no
                    right approve
                    do doc.perform
                        performed -> approved
                link next rework [noop] ()
                    right rework
                    do doc.perform
                        performed -> draft
                link next release [noop] ()
                    step-up no
                    right approve
                    do doc.perform
                        performed -> approved
                link next note [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review

            state approved terminal done success
                finalized
            """;

    @TempDir
    Path temp;

    private Fixture open(Path directory, LocalRemote remote, AccessCheck check) {
        return open(directory, remote, AccessCheckTest.rights(), check);
    }

    private static Fixture open(Path directory, LocalRemote remote, TestWorkflow workflow, AccessCheck check) {
        return DocumentTransitionsTest.openChecked(directory, remote, perDocumentDefinition(workflow),
                new TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY, check);
    }

    /** A document in review on the remote, with {@code main} seeded; returns the commit of the working branch. */
    private static ObjectId inReview(LocalRemote remote, DocumentKey key) {
        var main = seedMain(remote);
        return commit(remote.repository(), StoreReferences.target(key),
                stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "review"), main);
    }

    /** Returns {@code null} where the signature forbids it, as a check that returns no result does. */
    private static <T> @Nullable T nullValue() {
        return null;
    }

    private static PossibleTransitions.Entry entry(String id, String to, @Nullable String right, boolean finalizes,
            PossibleTransitions.@Nullable Reason reason) {
        return new PossibleTransitions.Entry(id, to, right, false, finalizes,
                reason == null ? YES : reason.granted(), reason);
    }

    @Test
    @DisplayName("GDR-FORMS-5: the transitions of the initial state with their rights; a denied right is not granted,"
            + " and the content follows the transition save")
    void initialState(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var check = new Recording(Map.of("edit", AccessResult.DENIED));
        try (var fixture = open(temp, remote, check)) {
            var possible = fixture.transitions().possible(AUTHOR, key);

            assertAll(
                    () -> assertEquals(FormsResult.ok(new PossibleTransitions("draft", NO, false, List.of(
                                    entry("save", "draft", "edit", false, PossibleTransitions.Reason.RIGHT_DENIED),
                                    entry("edit", "draft", null, false, null),
                                    entry("amend", "draft", "edit", false, PossibleTransitions.Reason.RIGHT_DENIED),
                                    entry("submit", "review", "submit", false, null)))),
                            possible, "the state, no change of the content, and the transitions in file order"),
                    () -> assertEquals(List.of(new AccessRequest("p-author", key, "edit"),
                                    new AccessRequest("p-author", key, "submit")), check.requests,
                            "once per distinct right, in the order of the transitions"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key))),
                            "no draft written"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "no working branch"),
                    () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a transition save without a right is granted without a call; a finalize is marked with"
            + " its step-up")
    void saveWithoutRight(@Remote LocalRemote remote) {
        var key = document();
        var working = inReview(remote, key);
        var check = new Recording(Map.of());
        try (var fixture = open(temp, remote, check)) {
            value(fixture.writer().fetch());

            var possible = fixture.transitions().possible(AUTHOR, key);

            assertAll(
                    () -> assertEquals(FormsResult.ok(new PossibleTransitions("review", YES, false, List.of(
                                    entry("save", "review", null, false, null),
                                    new PossibleTransitions.Entry("approve", "approved", "approve", true, true),
                                    entry("rework", "draft", "approve", false, null),
                                    entry("note", "review", null, false, null)))),
                            possible, "the state, the content may change, and the transitions in file order"),
                    () -> assertEquals(List.of("approve"), check.rights(),
                            "two transitions declare the same right: asked once; none for the transition save"),
                    () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(key)),
                            "the working branch unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"));
        }
    }

    @Test
    @DisplayName("ADR-0019: one transition for each reason; a check that cannot decide one right of three makes its"
            + " transitions unknown and the answer stays OK")
    void oneTransitionForEachReason(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        Map<String, AccessResult> decisions = new HashMap<>();
        var deciding = new Recording(decisions);
        try (var fixture = open(temp, remote, TestWorkflow.of(OFFER), deciding)) {
            IntegrityFixtures.submitted(fixture, key);
            var target = tip(remote.repository(), StoreReferences.target(key));
            deciding.requests.clear();
            decisions.putAll(Map.of("approve", AccessResult.UNAVAILABLE, "rework", AccessResult.DENIED));

            var possible = fixture.transitions().possible(AUTHOR, key);

            assertAll(
                    () -> assertEquals(FormsResult.ok(new PossibleTransitions("review", YES, false, List.of(
                                    entry("save", "review", "amend", false, null),
                                    entry("approve", "approved", "approve", true,
                                            PossibleTransitions.Reason.CHECK_UNDECIDED),
                                    entry("rework", "draft", "rework", false, PossibleTransitions.Reason.RIGHT_DENIED),
                                    entry("release", "approved", "approve", true,
                                            PossibleTransitions.Reason.CHECK_UNDECIDED),
                                    entry("note", "review", null, false, null)))), possible,
                            "OK: the transitions of the undecided right unknown, every other decided"),
                    () -> assertEquals(List.of(UNKNOWN, NO, UNKNOWN),
                            Objects.requireNonNull(possible.value()).transitions().stream()
                                    .map(PossibleTransitions.Entry::granted).filter(granted -> granted != YES)
                                    .toList(), "unknown for the undecided right, no for the denied one"),
                    () -> assertEquals(List.of("amend", "approve", "rework"), deciding.rights(),
                            "one question per distinct right"),
                    () -> assertEquals(target, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing written"));
        }
    }

    @Test
    @DisplayName("ADR-0019: a check that cannot decide the right of the transition save leaves the change of the"
            + " content unknown")
    void undecidedContent(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var check = new Recording(Map.of("edit", AccessResult.UNAVAILABLE));
        try (var fixture = open(temp, remote, check)) {
            var possible = fixture.transitions().possible(AUTHOR, key);

            assertAll(
                    () -> assertEquals(FormsResult.ok(new PossibleTransitions("draft", UNKNOWN, false, List.of(
                                    entry("save", "draft", "edit", false, PossibleTransitions.Reason.CHECK_UNDECIDED),
                                    entry("edit", "draft", null, false, null),
                                    entry("amend", "draft", "edit", false, PossibleTransitions.Reason.CHECK_UNDECIDED),
                                    entry("submit", "review", "submit", false, null)))), possible,
                            "OK, with the content and the transitions of that right unknown"),
                    () -> assertEquals(List.of("edit", "submit"), check.rights(), "the other right is still asked"));
        }
    }

    /** The outcome a call ends with for a reason of the offer. */
    private static FormsResult.@Nullable Outcome refusal(PossibleTransitions.@Nullable Reason reason) {
        if (reason == null) {
            return null;
        }
        return switch (reason) {
            case RIGHT_DENIED -> FormsOutcome.ACCESS_DENIED;
            case CHECK_UNDECIDED -> new FormsResult.PassedOn(StoreOutcome.UNAVAILABLE);
            case SAVED_CONTENT -> FormsOutcome.SAME_PERSON;
            case VERDICT_GIVEN -> FormsOutcome.VERDICT_GIVEN;
            case APPROVALS_MISSING -> FormsOutcome.APPROVALS_MISSING;
            case CHANGES_REQUESTED -> FormsOutcome.CHANGES_REQUESTED;
        };
    }

    @Test
    @DisplayName("ADR-0019: for each transition of a unit the offer and the call agree")
    void offerAndCallAgree(@Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        var workflow = TestWorkflow.of(OFFER);
        var refusals = List.of(FormsOutcome.ACCESS_DENIED, new FormsResult.PassedOn(StoreOutcome.UNAVAILABLE),
                FormsOutcome.SAME_PERSON);
        List<String> compared = new ArrayList<>();
        List<Executable> agreements = new ArrayList<>();
        for (String state : List.of("draft", "review")) {
            for (Transition transition : workflow.units().transitions(state)) {
                var key = document();
                Map<String, AccessResult> decisions = new HashMap<>();
                var deciding = new Recording(decisions);
                try (var fixture = open(Files.createDirectories(temp.resolve(state + "-" + transition.id())), remote,
                             workflow, deciding)) {
                    if ("review".equals(state)) {
                        IntegrityFixtures.submitted(fixture, key);
                    }
                    decisions.putAll(Map.of("approve", AccessResult.UNAVAILABLE, "rework",
                            AccessResult.DENIED, "edit", AccessResult.DENIED));
                    var offered = Objects.requireNonNull(fixture.transitions().possible(AUTHOR, key).value())
                            .transitions().stream().filter(entry -> entry.id().equals(transition.id())).findFirst()
                            .orElseThrow();

                    var performed = fixture.perform(AUTHOR, ATTESTATION, key, transition.id(), List.of());

                    var expected = refusal(offered.reason());
                    compared.add(state + "/" + transition.id() + " " + offered.granted());
                    agreements.add(() -> {
                        if (expected == null) {
                            assertFalse(refusals.contains(performed.outcome()), () -> state + "/" + transition.id()
                                    + ": granted, and the call is not refused for a reason of the offer: "
                                    + performed.outcome());
                        } else {
                            assertEquals(expected, performed.outcome(), state + "/" + transition.id());
                        }
                    });
                }
            }
        }

        agreements.add(() -> assertEquals(List.of("draft/save NO", "draft/edit YES", "draft/submit YES",
                "review/save YES", "review/approve UNKNOWN", "review/rework NO", "review/release UNKNOWN",
                "review/note YES"), compared, "every transition of the unit, each answer"));
        assertAll(agreements);
    }

    @Test
    @DisplayName("ADR-0019: the engine offers in every state the transitions the unit has from it, those of the review"
            + " and the reopening included")
    void engineOffersEveryTransition() {
        var reopening = TestWorkflow.of(IntegrityFixtures.REVIEWED).units();
        var now = Instant.now();

        assertAll(Stream.of(DocumentUnits.defaultUnits(), TestWorkflow.of(OFFER).units(), reopening)
                .flatMap(units -> units.states().stream().map(state -> (Executable) () -> assertEquals(
                        units.transitions(state), units.offered(state, now), units.reference() + " " + state))));
        assertAll(
                () -> assertEquals(List.of("save"), reopening.offered("approved", now).stream().map(Transition::id)
                        .toList(), "the reopening"),
                () -> assertEquals(List.of("save", "approve", "changes", "finalize", "withdraw"),
                        reopening.offered("review", now).stream().map(Transition::id).toList(), "the review"));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a check without a result ends the query as FAILED")
    void noResult(@Remote LocalRemote remote) {
        var key = document();
        inReview(remote, key);
        AccessCheck nothing = mock(AccessCheck.class);
        expect(nothing.check(anyObject(AccessRequest.class))).andReturn(nullValue());
        replay(nothing);
        try (var fixture = open(temp, remote, nothing)) {
            value(fixture.writer().fetch());

            var noResult = fixture.transitions().possible(AUTHOR, key);

            assertAll(
                    () -> assertEquals(FormsResult.passOn(StoreResult.passOn(GitResult.of(GitOutcome.FAILED,
                            "access: check: no result"))), noResult, "no result"),
                    () -> verify(nothing));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a caller without a pseudonym and an unreadable state are passed on, the check not asked")
    void failuresBeforeTheCheck(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var unreadable = document();
        commit(remote.repository(), StoreReferences.target(unreadable),
                Map.of(directory(unreadable) + DocumentLayout.DOCUMENT_FILE, bytes("- not a mapping\n")), main);
        // the test directory resolves only its one authority, so this caller has no pseudonym
        var unknown = Caller.of("unknown-authority", TestPersons.SUBJECT_PREFIX + "p-author");
        var check = new Recording(Map.of());
        try (var fixture = open(temp, remote, check)) {
            value(fixture.writer().fetch());
            var transitions = fixture.transitions();
            var other = new DocumentKey(value(DocumentCollection.of("others", DocumentCollection.Kind.PER_DOCUMENT)),
                    key.id());

            var withoutPseudonym = transitions.possible(unknown, key);
            var malformed = transitions.possible(AUTHOR, unreadable);

            assertAll(
                    () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.UNAVAILABLE,
                                    "the test directory knows one authority")), withoutPseudonym,
                            "the outcome of the directory"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), malformed.outcome(),
                            "the unreadable file"),
                    () -> assertThrows(IllegalArgumentException.class, () -> transitions.possible(AUTHOR, other),
                            "a key of another collection"),
                    () -> assertEquals(List.of(), check.requests, "the check is not asked"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: the default workflow answers every transition granted, without a check; a state without"
            + " the transition save takes no content")
    void withoutRights(@Remote LocalRemote remote) {
        seedMain(remote);
        var approved = document();
        commit(remote.repository(), StoreReferences.target(approved),
                stored(directory(approved) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "approved"),
                Objects.requireNonNull(tip(remote.repository(), StoreReferences.MAIN)));
        var key = document();
        try (var fixture = DocumentTransitionsTest.open(temp, remote,
                     perDocumentDefinition(TestWorkflow.defaults()), new TestSigning(Integer.MAX_VALUE))) {
            value(fixture.writer().fetch());

            var possible = fixture.transitions().possible(AUTHOR, key);
            var finalized = fixture.transitions().possible(AUTHOR, approved);

            assertAll(
                    () -> assertEquals(FormsResult.ok(new PossibleTransitions("draft", YES, false, List.of(
                                    entry("save", "draft", null, false, null),
                                    entry("edit", "draft", null, false, null),
                                    entry("submit", "review", null, false, null)))), possible,
                            "the transitions of the default workflow from draft"),
                    () -> assertEquals(FormsResult.ok(new PossibleTransitions("approved", NO, false, List.of(
                                    entry("revise", "draft", null, false, null),
                                    new PossibleTransitions.Entry("supersede", "superseded", null, true, true)))),
                            finalized, "approved offers no transition save"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: an entry is granted exactly without a reason, and unknown exactly for an undecided check")
    void entryAndReason() {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> new PossibleTransitions.Entry("a", "b", null,
                        false, false, YES, PossibleTransitions.Reason.RIGHT_DENIED), "granted with a reason"),
                () -> assertThrows(IllegalArgumentException.class, () -> new PossibleTransitions.Entry("a", "b", null,
                        false, false, NO, null), "not granted without a reason"),
                () -> assertThrows(IllegalArgumentException.class, () -> new PossibleTransitions.Entry("a", "b", null,
                        false, false, NO, PossibleTransitions.Reason.CHECK_UNDECIDED), "an undecided check is unknown"),
                () -> assertEquals(List.of(NO, UNKNOWN, NO, NO, NO, NO), Stream.of(PossibleTransitions.Reason.values())
                        .map(PossibleTransitions.Reason::granted).toList(), "what each reason says"));
    }
}
