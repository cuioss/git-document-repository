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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.commit;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.perDocumentDefinition;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.stored;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static de.cuioss.git.document.forms.IntegrityFixtures.refused;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.AccessCheckTest.Recording;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The act {@code save} of a state (GDR-FORMS-5, ADR-0019): a right stands on an act and never on a state; the id
 * {@code save} is reserved for the act that saves the content of its state, stays in that state on the mechanism
 * {@code save} and may stand once in each state, while every other id stays unique in the unit; another act that
 * carries changed content asks its own right and the right of the act {@code save} of its state and is refused in a
 * state that offers none; and the transition {@code gdr-reopen} asks the right of the act {@code save} of the state
 * it reopens to.
 * <p>
 * The units, the rules, the rights, the outcomes and the details are the contract and kept as literals; ULIDs are
 * generated.
 */
@DisplayName("The act save of a state (GDR-FORMS-5, ADR-0019)")
class ActSaveTest {

    private static final Caller AUTHOR = TestPersons.caller("p-author");

    /** The act {@code save} in two states, each with a right of its own; {@code approved} offers none. */
    private static final String SAVES = """
            start draft

            state draft
                link next save [noop] ()
                    mechanism save
                    right edit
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
                link next rework [noop] ()
                    do doc.perform
                        performed -> draft
                link next hold [noop] ()
                    do doc.perform
                        performed -> held

            state held
                link next release [noop] ()
                    right submit
                    do doc.perform
                        performed -> review
            """;

    private static FormsResult<TestWorkflow> parse(String body) {
        return TestWorkflow.parse(body, null);
    }

    private static FormsResult<TestWorkflow> malformed(String detail) {
        return new FormsResult<>(new FormsResult.PassedOn(StoreOutcome.MALFORMED), null, detail);
    }

    @Nested
    @DisplayName("the unit")
    class TheUnit {

        @Test
        @DisplayName("GDR-FORMS-5: a right on a state is refused with the place and the rule")
        void rightOnAStateIsRefused() {
            var parsed = parse("""
                    start draft

                    state draft
                        right edit
                        link next submit [noop] ()
                            do doc.perform
                                performed -> review

                    state review terminal done success
                    """);

            assertEquals(malformed("workflows/w.cwf:9:5: dsl.clause-place"), parsed,
                    "the place of the clause and the rule of the engine");
        }

        @Test
        @DisplayName("ADR-0019, answer 1: the act save stands once in each state, each with its own right")
        void saveStandsInEveryState() {
            var units = TestWorkflow.of(SAVES).units();

            assertAll(
                    () -> assertEquals(FormsResult.ok(new Transition("save", "draft", "draft", Mechanism.SAVE, false,
                            "edit")), units.transition("save", "draft"), "the act save of draft"),
                    () -> assertEquals(FormsResult.ok(new Transition("save", "review", "review", Mechanism.SAVE, false,
                            "amend")), units.transition("save", "review"), "the act save of review"),
                    () -> assertEquals(FormsResult.of(FormsOutcome.TRANSITION_REFUSED,
                                    "transition: not allowed in the current state"), units.transition("save", "held"),
                            "a state without the act"),
                    () -> assertEquals(List.of("save", "submit"),
                            units.transitions("draft").stream().map(Transition::id).toList(), "the acts of draft"),
                    () -> assertEquals(List.of("save", "rework", "hold"),
                            units.transitions("review").stream().map(Transition::id).toList(), "the acts of review"));
        }

        @Test
        @DisplayName("ADR-0019, answer 1: every other id stays unique in the unit")
        void otherIdsStayUnique() {
            var parsed = parse("""
                    start draft

                    state draft
                        link next submit [noop] ()
                            do doc.perform
                                performed -> review

                    state review
                        link next submit [noop] ()
                            do doc.perform
                                performed -> draft
                    """);

            assertEquals(malformed("workflows/w.cwf:14:5: document.transition-id"), parsed, "the second use");
        }

        @Test
        @DisplayName("ADR-0019, answer 1: the id save is reserved for an act that stays in its state on the mechanism"
                + " save")
        void saveIsReserved() {
            var leaving = parse("""
                    start draft

                    state draft
                        link next save [noop] ()
                            mechanism save
                            do doc.perform
                                performed -> review

                    state review terminal done success
                    """);
            var onAnotherMechanism = parse("""
                    start draft

                    state draft
                        link next save [noop] ()
                            mechanism intermediate-save
                            do doc.perform
                                performed -> draft
                        link next submit [noop] ()
                            do doc.perform
                                performed -> review

                    state review terminal done success
                    """);
            var finalizing = parse("""
                    start draft

                    state draft
                        link next submit [noop] ()
                            do doc.perform
                                performed -> approved

                    state approved
                        finalized
                        link next save [noop] ()
                            do doc.perform
                                performed -> approved
                    """);

            assertAll(
                    () -> assertEquals(malformed("workflows/w.cwf:9:5: document.save"), leaving,
                            "an act save that leaves its state"),
                    () -> assertEquals(malformed("workflows/w.cwf:9:5: document.save"), onAnotherMechanism,
                            "an act save on intermediate-save"),
                    () -> assertEquals(malformed("workflows/w.cwf:15:5: document.save"), finalizing,
                            "an act save that finalizes by default"));
        }

        @Test
        @DisplayName("ADR-0019, answer 1: the act save requires no identity verification and declares no"
                + " distinct-from, and stands once in its state")
        void saveCarriesARightOnly() {
            var unit = """
                    start draft

                    state draft
                        link next save [noop] ()
                            mechanism save
                            %s
                            do doc.perform
                                performed -> draft
                        link next submit [noop] ()
                            do doc.perform
                                performed -> review

                    state review terminal done success
                    """;
            var twice = parse("""
                    start draft

                    state draft
                        link next save [noop] ()
                            mechanism save
                            do doc.perform
                                performed -> draft
                        link next save [noop] ()
                            mechanism save
                            do doc.perform
                                performed -> draft
                        link next submit [noop] ()
                            do doc.perform
                                performed -> review

                    state review terminal done success
                    """);

            assertAll(
                    () -> assertEquals(malformed("workflows/w.cwf:9:5: document.save"),
                            parse(unit.formatted("step-up yes")), "identity verification on the act save"),
                    () -> assertEquals(malformed("workflows/w.cwf:9:5: document.save"),
                            parse(unit.formatted("distinct-from submit")), "distinct-from on the act save"),
                    () -> assertTrue(parse(unit.formatted("step-up no")).isOk(), "step-up no says what holds anyway"),
                    () -> assertEquals(malformed("workflows/w.cwf:13:5: verify.graph"), twice,
                            "the act save twice in one state"));
        }

        @Test
        @DisplayName("GDR-FORMS-5: the default unit offers the act save in draft and in review, without a right")
        void defaultUnit() {
            var units = DocumentUnits.defaultUnits();

            assertAll(
                    () -> assertEquals(FormsResult.ok(new Transition("save", "draft", "draft", Mechanism.SAVE, false,
                            null)), units.transition("save", "draft"), "draft"),
                    () -> assertEquals(FormsResult.ok(new Transition("save", "review", "review", Mechanism.SAVE, false,
                            null)), units.transition("save", "review"), "review"),
                    () -> assertEquals(List.of("revise", "supersede"),
                            units.transitions("approved").stream().map(Transition::id).toList(),
                            "approved offers none"),
                    () -> assertEquals(List.of("save", "edit", "submit"),
                            units.transitions("draft").stream().map(Transition::id).toList(), "the acts of draft"));
        }

        @Test
        @DisplayName("GDR-FORMS-18: gdr-reopen asks the right of the act save of the state it reopens to")
        void reopeningAsksTheRightOfSave() {
            var units = TestWorkflow.of("""
                    reopen-on-save draft
                    start draft

                    state draft
                        link next save [noop] ()
                            mechanism save
                            right edit
                            do doc.perform
                                performed -> draft
                        link next approve [noop] ()
                            right approve
                            do doc.perform
                                performed -> approved

                    state approved terminal done success
                        finalized
                    """).units();

            assertEquals(List.of(new Transition("gdr-reopen", "approved", "draft", Mechanism.SAVE, false, "edit")),
                    units.transitions("approved"), "the right of the act save of draft");
        }

        @Test
        @DisplayName("GDR-FORMS-18: reopen-on-save names a state that offers the act save")
        void reopeningNeedsTheActSave() {
            var parsed = parse("""
                    reopen-on-save draft
                    start draft

                    state draft
                        link next approve [noop] ()
                            do doc.perform
                                performed -> approved

                    state approved terminal done success
                        finalized
                    """);

            assertEquals(malformed("workflows/w.cwf:6:1: document.reopen-on-save"), parsed,
                    "the place of the clause and the rule");
        }
    }

    @Nested
    @DisplayName("a call with changed content")
    class ChangedContent {

        @TempDir
        Path temp;

        private Fixture open(LocalRemote remote, AccessCheck check) {
            var fixture = DocumentTransitionsTest.openChecked(temp, remote,
                    perDocumentDefinition(TestWorkflow.of(SAVES)), new TestSigning(Integer.MAX_VALUE),
                    DocumentTransitionsTest.VERIFY_EVERY, check);
            value(fixture.writer().fetch());
            return fixture;
        }

        private static void seed(LocalRemote remote, DocumentKey key, String state) {
            commit(remote.repository(), StoreReferences.target(key),
                    stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", state), seedMain(remote));
        }

        private static List<GitTreeEdit> retitled(DocumentKey key) {
            return List.of(new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE,
                    data("Changed", "owner")));
        }

        private static Object title(LocalRemote remote, DocumentKey key) {
            return DocumentTransitionsTest.decoded(remote, StoreReferences.target(key), key).get("title");
        }

        @Test
        @DisplayName("ADR-0019, answer 2: another act with edits asks its own right and the right of the act save")
        void otherActAsksBothRights(@Remote LocalRemote remote) {
            var key = document();
            seed(remote, key, "draft");
            var check = new Recording(Map.of());
            try (var fixture = open(remote, check)) {
                performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", retitled(key)));

                assertAll(
                        () -> assertEquals(List.of("submit", "edit"), check.rights(),
                                "its own right, then the right of the act save of draft"),
                        () -> assertEquals("Changed", title(remote, key), "the content is saved"));
            }
        }

        @Test
        @DisplayName("GDR-FORMS-18: a call of gdr-reopen asks the right of the act save of the state it reopens to,"
                + " and a denial writes nothing")
        void reopeningCallAsksTheRightOfSave(@Remote LocalRemote remote) {
            var key = document();
            seed(remote, key, "approved");
            var seeded = tip(remote.repository(), StoreReferences.target(key));
            var check = new Recording(Map.of("edit", AccessResult.DENIED));
            var reopening = """
                    reopen-on-save draft
                    start draft

                    state draft
                        link next save [noop] ()
                            mechanism save
                            right edit
                            do doc.perform
                                performed -> draft
                        link next approve [noop] ()
                            step-up no
                            do doc.perform
                                performed -> approved

                    state approved terminal done success
                        finalized
                    """;
            try (var fixture = DocumentTransitionsTest.openChecked(temp, remote,
                         perDocumentDefinition(TestWorkflow.of(reopening)), new TestSigning(Integer.MAX_VALUE),
                         DocumentTransitionsTest.VERIFY_EVERY, check)) {
                value(fixture.writer().fetch());

                var denied = fixture.perform(AUTHOR, ATTESTATION, key, DocumentUnits.REOPEN_ID, retitled(key));

                assertAll(
                        () -> assertEquals(refused(FormsOutcome.ACCESS_DENIED, "access: denied"), denied,
                                "denied by the right of the act save of draft"),
                        () -> assertEquals(List.of("edit"), check.rights(), "the one right asked"),
                        () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                                "nothing written"));
            }
        }

        @Test
        @DisplayName("ADR-0019, answer 2: an act without a right of its own is refused for changed content by the"
                + " right of the act save")
        void rightOfSaveDeniesAnotherAct(@Remote LocalRemote remote) {
            var key = document();
            seed(remote, key, "review");
            var seeded = tip(remote.repository(), StoreReferences.target(key));
            var check = new Recording(Map.of("amend", AccessResult.DENIED));
            try (var fixture = open(remote, check)) {
                var withEdits = fixture.perform(AUTHOR, ATTESTATION, key, "rework", retitled(key));
                var unchanged = tip(remote.repository(), StoreReferences.target(key));
                var without = fixture.perform(AUTHOR, ATTESTATION, key, "rework", List.of());

                assertAll(
                        () -> assertEquals(refused(FormsOutcome.ACCESS_DENIED, "access: denied for changed content"),
                                withEdits, "with edits"),
                        () -> assertEquals(seeded, unchanged, "nothing written"),
                        () -> assertEquals(List.of("amend"), check.rights(), "asked once, for the call with edits"),
                        () -> assertEquals(FormsOutcome.OK, without.outcome(),
                                () -> "without changed content its own right alone: " + without.detail()));
            }
        }

        @Test
        @DisplayName("ADR-0019, answer 2: in a state without the act save a call with edits is refused before a right"
                + " is asked, and one without changed content is performed")
        void stateWithoutSaveTakesNoContent(@Remote LocalRemote remote) {
            var key = document();
            seed(remote, key, "held");
            var seeded = tip(remote.repository(), StoreReferences.target(key));
            var check = new Recording(Map.of());
            try (var fixture = open(remote, check)) {
                var withEdits = fixture.perform(AUTHOR, ATTESTATION, key, "release", retitled(key));
                var asked = List.copyOf(check.rights());
                var unchanged = tip(remote.repository(), StoreReferences.target(key));
                value(fixture.writer().draft(AUTHOR, key, retitled(key), "Autosave"));
                var withDraft = fixture.perform(AUTHOR, ATTESTATION, key, "release", List.of());
                var discarded = fixture.writer().discardDraft(AUTHOR, key);
                var without = fixture.perform(AUTHOR, ATTESTATION, key, "release", List.of());

                Result noSave = refused(FormsOutcome.TRANSITION_REFUSED,
                        "content: the current state offers no save");
                assertAll(
                        () -> assertEquals(noSave, withEdits, "with edits"),
                        () -> assertEquals(List.of(), asked, "no right is asked"),
                        () -> assertEquals(seeded, unchanged, "nothing written"),
                        () -> assertEquals(noSave, withDraft, "with changed content in the draft of the caller"),
                        () -> assertTrue(discarded.isOk(), "the draft is discarded"),
                        () -> assertEquals(FormsOutcome.OK, without.outcome(),
                                () -> "without changed content: " + without.detail()),
                        () -> assertEquals("First", title(remote, key), "the content as it was"),
                        () -> assertEquals("review", DocumentTransitionsTest.state(remote.repository(),
                                        StoreReferences.target(key), directory(key) + DocumentLayout.DOCUMENT_FILE),
                                "the state entered"));
            }
        }

        @Test
        @DisplayName("ADR-0019, answer 2: content written into the draft after the check of a state without the act"
                + " save is not saved")
        void draftWrittenAfterTheCheck(@Remote LocalRemote remote) {
            var key = document();
            seed(remote, key, "held");
            var seeded = tip(remote.repository(), StoreReferences.target(key));
            var caller = TestPersons.caller("p-slipping");
            try (var fixture = open(remote, new Recording(Map.of()))) {
                TestPersons.beforeLookup(caller, 1,
                        () -> value(fixture.writer().draft(caller, key, retitled(key), "Autosave")));

                var result = fixture.perform(caller, ATTESTATION, key, "release", List.of());

                assertAll(
                        () -> assertEquals(Optional.of("draft: content written during the call"), result.detail(),
                                "refused on its attempt"),
                        () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)),
                                "the target branch unchanged"));
            } finally {
                TestPersons.forget(caller);
            }
        }
    }
}
