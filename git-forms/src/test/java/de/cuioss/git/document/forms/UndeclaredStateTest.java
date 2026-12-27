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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.savedThrough;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.refused;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.AccessCheckTest.Recording;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.eclipse.jgit.lib.ObjectId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A document whose file holds a state the workflow does not declare, as after the state was renamed in or removed
 * from the workflow file (GDR-FORMS-17, GDR-FORMS-5), against a {@code git-testing} local remote: the workflow
 * answers neither the frozen mark nor the right the state had, so every write of the document is refused before
 * anything is written and on every attempt of a save, and the query of the possible transitions offers nothing.
 * <p>
 * The workflows, the outcome and its detail are the contract and kept as literals; ULIDs are generated.
 */
@DisplayName("DocumentTransitions and Attachments, a state the workflow does not declare")
class UndeclaredStateTest {

    /** The workflow after its frozen state {@code released}, which declared the right {@code archive}, was renamed. */
    private static final String RENAMED = """
            states: [draft, review, { name: published, finalized: true, frozen: true, right: archive }]
            transitions:
              - { id: edit,    from: draft,  to: draft,     mechanism: intermediate-save }
              - { id: submit,  from: draft,  to: review,    mechanism: save }
              - { id: release, from: review, to: published, mechanism: finalize, step-up: false }
            """;

    private static final String DETAIL = "state: not declared by the workflow";

    private static final Result UNDECLARED = refused(new FormsResult.PassedOn(StoreOutcome.MALFORMED), DETAIL);

    @TempDir
    Path temp;

    private Fixture open(LocalRemote remote, Recording check) {
        var fixture = DocumentTransitionsTest.openChecked(temp, remote,
                StageOperationsTest.definition(StageOperationsTest.workflow(RENAMED, false)),
                new TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY, check);
        value(fixture.writer().fetch());
        return fixture;
    }

    @Test
    @DisplayName("GDR-FORMS-17: after its frozen state with a right was renamed, reopen, complete, attach and a"
            + " transition are refused, nothing is written, and the possible transitions offer nothing")
    void renamedFrozenStateWithARight(@Remote LocalRemote remote) {
        var key = document();
        var seeded = StageOperationsTest.seed(remote, key, "released",
                StageOperationsTest.completed(Map.of("relevant", false)), null, null);
        var check = new Recording(Map.of());
        var content = bytes("an offer");
        try (var fixture = open(remote, check)) {
            var attachments = new Attachments(fixture.writer(), DocumentTransitionsTest.perDocument(),
                    StageOperationsTest.schema(), StageOperationsTest.workflow(RENAMED, false), check);

            var reopened = fixture.transitions().reopen(AUTHOR, ATTESTATION, key, "triage",
                    DocumentTransitions.Change.of(List.of(new GitTreeEdit.Put(directory(key) + StageOperationsTest.NOTES,
                            bytes("Changed after the release.\n"))), "Reopen"));
            var completed = fixture.transitions().complete(AUTHOR, ATTESTATION, key, "response",
                    DocumentTransitions.Change.of(List.of(), "Complete"));
            var attached = attachments.attach(AUTHOR, key, "offer.txt", "text/plain",
                    new ByteArrayInputStream(content), content.length, "Attach");
            var released = fixture.perform(AUTHOR, ATTESTATION, key, "release", List.of());
            var possible = fixture.transitions().possible(AUTHOR, key);

            assertAll(
                    () -> assertEquals(UNDECLARED, reopened, "reopen with an edit, with a detail that names no state"),
                    () -> assertEquals(UNDECLARED, completed, "complete"),
                    () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, DETAIL)), attached,
                            "attach"),
                    () -> assertEquals(UNDECLARED, released, "a transition"),
                    () -> assertEquals(FormsResult.ok(new PossibleTransitions("released", false, false, List.of())),
                            possible, "not editable and no transition"),
                    () -> assertEquals(List.of(), check.rights(), "no right is asked for a state without rules"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)), "nothing saved"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key))),
                            "no draft written"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-17: a stage operation whose branch a commit with an undeclared state reached during the"
            + " call is refused on the attempt")
    void undeclaredStateOnTheAttempt(@Remote LocalRemote remote) {
        var key = document();
        var target = StoreReferences.target(key);
        var inReview = StageOperationsTest.seed(remote, key, "review",
                StageOperationsTest.completed(Map.of("relevant", false)), null, null);
        var racing = TestPersons.caller("p-racing-undeclared");
        try (var fixture = open(remote, new Recording(Map.of()))) {
            // before the save of the operation, after its state was read as review and its draft written
            ObjectId[] moved = new ObjectId[1];
            TestPersons.beforeLookup(racing, 2, () -> {
                Map<String, byte[]> files = new LinkedHashMap<>();
                files(remote.repository(), target).forEach((path, text) -> files.put(path, bytes(text)));
                files.put(directory(key) + DocumentLayout.DOCUMENT_FILE, data("A title", "owner", "released"));
                moved[0] = savedThrough(remote.repository(), target, "release", files, inReview);
            });

            var reopened = fixture.transitions().reopen(racing, ATTESTATION, key, "triage",
                    DocumentTransitions.Change.of(List.of(), "Reopen"));

            assertAll(
                    () -> assertEquals(UNDECLARED, reopened, "refused on the attempt, against the tip it commits on"),
                    () -> assertEquals(moved[0], tip(remote.repository(), target), "nothing saved onto it"),
                    () -> assertTrue(StageOperationsTest.hasCompletion(StageOperationsTest.partOnRemote(remote, key,
                            "triage")), "the completion of the stage kept"));
        } finally {
            TestPersons.forget(racing);
        }
    }
}
