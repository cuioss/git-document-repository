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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.commit;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.perDocumentDefinition;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.mock;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;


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
import org.eclipse.jgit.lib.ObjectId;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The query of the possible transitions (GDR-FORMS-5) against a {@code git-testing} local remote:
 * {@link DocumentTransitions#possible} answers, for a document and a user, the transitions whose {@code from} is the
 * current state, each with its id, the state it enters, its right, whether it requires identity verification, whether
 * it finalizes and whether the user holds its right, and whether the user may edit in that state; the
 * {@link AccessCheck} is asked once per distinct right, a denied right is no refusal of the query, a check that cannot
 * decide ends it, and nothing is written.
 * <p>
 * The workflow, the rights and the outcomes are the contract and kept as literals; ULIDs are generated.
 */
@DisplayName("DocumentTransitions, the possible transitions (GDR-FORMS-5)")
class PossibleTransitionsTest {

    private static final Caller AUTHOR = TestPersons.caller("p-author");

    @TempDir
    Path temp;

    private Fixture open(Path directory, LocalRemote remote, AccessCheck check) {
        return DocumentTransitionsTest.openChecked(directory, remote, perDocumentDefinition(AccessCheckTest.rights()),
                new TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY, check);
    }

    /** A document in review on the remote, with {@code main} seeded; returns the commit of the working branch. */
    private static ObjectId inReview(LocalRemote remote, DocumentKey key) {
        var main = seedMain(remote);
        return commit(remote.repository(), StoreReferences.target(key),
                Map.of(directory(key) + DocumentLayout.DOCUMENT_FILE, data("First", "owner", "review")), main);
    }

    /** Returns {@code null} where the signature forbids it, as a check that returns no result does. */
    private static <T> @Nullable T nullValue() {
        return null;
    }

    @Test
    @DisplayName("GDR-FORMS-5: the transitions of the initial state with their rights; a denied right is not granted")
    void initialState(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var check = new Recording(Map.of("edit", AccessResult.DENIED));
        try (var fixture = open(temp, remote, check)) {
            var possible = fixture.transitions().possible(AUTHOR, key);

            assertAll(
                    () -> assertEquals(FormsResult.ok(new PossibleTransitions("draft", false, List.of(
                                    new PossibleTransitions.Entry("edit", "draft", null, false, false, true),
                                    new PossibleTransitions.Entry("amend", "draft", "edit", false, false, false),
                                    new PossibleTransitions.Entry("submit", "review", "submit", false, false, true)))),
                            possible, "the state, no edit, and the transitions from draft in file order"),
                    () -> assertEquals(List.of(new AccessRequest("p-author", key, "edit"),
                                    new AccessRequest("p-author", key, "submit")), check.requests,
                            "once per distinct right, the right of the state first"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key))),
                            "no draft written"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.target(key)), "no working branch"),
                    () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a state without a right is editable without a call; a finalize is marked with its step-up")
    void stateWithoutRight(@Remote LocalRemote remote) {
        var key = document();
        var working = inReview(remote, key);
        var check = new Recording(Map.of());
        try (var fixture = open(temp, remote, check)) {
            value(fixture.writer().fetch());

            var possible = fixture.transitions().possible(AUTHOR, key);

            assertAll(
                    () -> assertEquals(FormsResult.ok(new PossibleTransitions("review", true, List.of(
                                    new PossibleTransitions.Entry("approve", "approved", "approve", true, true, true),
                                    new PossibleTransitions.Entry("rework", "draft", "approve", false, false, true),
                                    new PossibleTransitions.Entry("note", "review", null, false, false, true)))),
                            possible, "the state, editable, and the transitions from review in file order"),
                    () -> assertEquals(List.of("approve"), check.rights(),
                            "two transitions declare the same right: asked once; none for the state"),
                    () -> assertEquals(working, tip(remote.repository(), StoreReferences.target(key)),
                            "the working branch unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a check that cannot decide ends the query as UNAVAILABLE, one without a result as FAILED")
    void unavailableAndNoResult(@Remote LocalRemote remote) throws Exception {
        var key = document();
        inReview(remote, key);
        AccessCheck nothing = mock(AccessCheck.class);
        expect(nothing.check(anyObject(AccessRequest.class))).andReturn(nullValue());
        replay(nothing);
        FormsResult<PossibleTransitions> unavailable;
        FormsResult<PossibleTransitions> noResult;
        try (var fixture = open(temp, remote, new Recording(Map.of("approve", AccessResult.UNAVAILABLE)))) {
            value(fixture.writer().fetch());
            unavailable = fixture.transitions().possible(AUTHOR, key);
        }
        try (var fixture = open(Files.createDirectories(temp.resolve("second")), remote, nothing)) {
            value(fixture.writer().fetch());
            noResult = fixture.transitions().possible(AUTHOR, key);
        }

        assertAll(
                () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.UNAVAILABLE,
                        "access: the check could not decide")), unavailable, "passed on, no partial answer"),
                () -> assertEquals(FormsResult.passOn(StoreResult.passOn(GitResult.of(GitOutcome.FAILED,
                        "access: check: no result"))), noResult, "no result"),
                () -> verify(nothing));
    }

    @Test
    @DisplayName("GDR-FORMS-5: a check that cannot decide the right of the state ends the query as UNAVAILABLE")
    void unavailableStateRight(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var check = new Recording(Map.of("edit", AccessResult.UNAVAILABLE));
        try (var fixture = open(temp, remote, check)) {
            var possible = fixture.transitions().possible(AUTHOR, key);

            assertAll(
                    () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.UNAVAILABLE,
                            "access: the check could not decide")), possible, "passed on, no partial answer"),
                    () -> assertEquals(List.of("edit"), check.rights(),
                            "the query ends with the right of the state, no transition is asked"));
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
    @DisplayName("GDR-FORMS-5: a workflow without rights answers every transition granted, without a check")
    void withoutRights(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = DocumentTransitionsTest.open(temp, remote,
                     perDocumentDefinition(Workflow.defaultWorkflow()), new TestSigning(Integer.MAX_VALUE))) {
            var possible = fixture.transitions().possible(AUTHOR, key);

            assertEquals(FormsResult.ok(new PossibleTransitions("draft", true, List.of(
                            new PossibleTransitions.Entry("edit", "draft", null, false, false, true),
                            new PossibleTransitions.Entry("submit", "review", null, false, false, true)))), possible,
                    "the transitions of the default workflow from draft");
        }
    }
}
