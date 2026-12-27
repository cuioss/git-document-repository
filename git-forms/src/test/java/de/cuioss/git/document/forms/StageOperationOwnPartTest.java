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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.StageOperationsTest.AUTHOR;
import static de.cuioss.git.document.forms.StageOperationsTest.completed;
import static de.cuioss.git.document.forms.StageOperationsTest.completionOf;
import static de.cuioss.git.document.forms.StageOperationsTest.hasCompletion;
import static de.cuioss.git.document.forms.StageOperationsTest.part;
import static de.cuioss.git.document.forms.StageOperationsTest.partOnRemote;
import static de.cuioss.git.document.forms.StageOperationsTest.seed;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A stage operation whose call edits the part of its own stage (GDR-FORMS-5), against a {@code git-testing} local
 * remote: the edit is the content of the part the operation writes, so one call saves the part and completes or
 * reopens its stage, the content is validated as the part, and no edit of a caller is dropped with a success.
 * <p>
 * The parts, the outcomes and the details are the contract and kept as literals; ULIDs are generated.
 */
@DisplayName("DocumentTransitions, a stage operation with an edit of its own part (GDR-FORMS-5)")
class StageOperationOwnPartTest {

    @TempDir
    Path temp;

    private Fixture open(LocalRemote remote) {
        var fixture = DocumentTransitionsTest.open(temp, remote, StageOperationsTest.definition(false),
                new TestSigning(Integer.MAX_VALUE));
        value(fixture.writer().fetch());
        return fixture;
    }

    private static String responsePath(DocumentKey key) {
        return directory(key) + "parts/response.yaml";
    }

    private static DocumentTransitions.Change change(GitTreeEdit edit) {
        return DocumentTransitions.Change.of(List.of(edit), "Stage operation");
    }

    private static GitTreeEdit answer(DocumentKey key, String answer) {
        return new GitTreeEdit.Put(responsePath(key), part("response", Map.of("answer", answer)));
    }

    @Test
    @DisplayName("GDR-FORMS-5: complete with an edit of the part of its stage saves the edit and completes it")
    void completeSavesTheEditOfItsPart(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, completed(Map.of("relevant", false)), null, Map.of("answer", "old"));
        try (var fixture = open(remote)) {

            var result = fixture.transitions().complete(AUTHOR, ATTESTATION, key, "response",
                    change(answer(key, "new")));

            var saved = partOnRemote(remote, key, "response");
            assertAll(
                    () -> assertInstanceOf(Result.Performed.class, result,
                            () -> "performed: " + result.outcome() + " " + result.detail()),
                    () -> assertEquals("new", saved.get("answer"), "the answer of the call, not the one the branch held"),
                    () -> assertEquals("p-author", completionOf(saved) instanceof Map<?, ?> completion
                            ? completion.get("by") : null, "completed by the caller, for the content of the call"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: reopen with an edit of the part of its stage saves the edit without the completion")
    void reopenSavesTheEditOfItsPart(@Remote LocalRemote remote) {
        var key = document();
        seed(remote, key, completed(Map.of("relevant", false)), null, completed(Map.of("answer", "old")));
        try (var fixture = open(remote)) {

            var result = fixture.transitions().reopen(AUTHOR, ATTESTATION, key, "response",
                    change(answer(key, "new")));

            var saved = partOnRemote(remote, key, "response");
            assertAll(
                    () -> assertInstanceOf(Result.Performed.class, result,
                            () -> "performed: " + result.outcome() + " " + result.detail()),
                    () -> assertEquals("new", saved.get("answer"), "the answer of the call"),
                    () -> assertFalse(hasCompletion(saved), "reopened"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: the edit of the part is validated as the part: one without a mandatory field, a"
            + " deletion and one that cannot be decoded complete nothing")
    void editOfThePartIsValidated(@Remote LocalRemote remote) {
        var key = document();
        var seeded = seed(remote, key, completed(Map.of("relevant", false)), null, Map.of("answer", "old"));
        try (var fixture = open(remote)) {

            var withoutAnswer = fixture.transitions().complete(AUTHOR, ATTESTATION, key, "response",
                    change(new GitTreeEdit.Put(responsePath(key), part("response", Map.of()))));
            var deleted = fixture.transitions().complete(AUTHOR, ATTESTATION, key, "response",
                    change(new GitTreeEdit.Delete(responsePath(key))));
            var undecodable = fixture.transitions().complete(AUTHOR, ATTESTATION, key, "response",
                    change(new GitTreeEdit.Put(responsePath(key), bytes("answer: [\n"))));

            assertAll(
                    () -> assertEquals(FormsOutcome.MANDATORY_FIELDS_MISSING, withoutAnswer.outcome(),
                            "the part of the call lacks the answer, although the branch holds one"),
                    () -> assertEquals(FormsOutcome.MANDATORY_FIELDS_MISSING, deleted.outcome(),
                            "a deleted part has no field"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), undecodable.outcome(),
                            "a part that cannot be decoded"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)), "nothing saved"),
                    () -> assertEquals("old", partOnRemote(remote, key, "response").get("answer"),
                            "the branch keeps its answer"));
        }
    }
}
