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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.perDocumentDefinition;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.IntegrityFixtures.REVIEWER;
import static de.cuioss.git.document.forms.IntegrityFixtures.perform;
import static de.cuioss.git.document.forms.IntegrityFixtures.refused;
import static de.cuioss.git.document.forms.IntegrityFixtures.submitted;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A document another writer moved into another state after the clone was read (GDR-FORMS-5), against a
 * {@code git-testing} local remote: the attempt of the save reads the state of the tip it commits on and refuses the
 * transition, which does not leave that state, so of two transitions out of one state one is recorded.
 * <p>
 * The workflow, the outcome and its detail are the contract and kept as literals; ULIDs are generated.
 */
@EnableGeneratorController
@DisplayName("DocumentTransitions, a document in another state at the attempt of the save (GDR-FORMS-5)")
class StateMovedTest {

    @TempDir
    Path temp;

    @ParameterizedTest(name = "GDR-FORMS-5: {0} out of a state the document left on the remote is refused, the branch"
            + " unchanged")
    @ValueSource(strings = {"rework", "approve"})
    void refusedOnTheAttempt(String transition, @Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        try (var fixture = DocumentTransitionsTest.open(temp, remote,
                     perDocumentDefinition(IntegrityFixtures.workflow(IntegrityFixtures.WORKFLOW)),
                     new TestSigning(Integer.MAX_VALUE))) {
            submitted(fixture, key);
            Map<String, byte[]> moved = new LinkedHashMap<>();
            files(remote.repository(), target).forEach((path, text) -> moved.put(path, bytes(text)));
            moved.put(TestWorkflow.statusPath(directory(key) + DocumentLayout.DOCUMENT_FILE),
                    TestWorkflow.status("draft"));
            // the clone still shows the document in review
            var elsewhere = commit(remote.repository(), target, moved,
                    Objects.requireNonNull(tip(remote.repository(), target), "the submitted document"));

            var result = perform(fixture, REVIEWER, key, transition);

            assertAll(
                    () -> assertEquals(refused(FormsOutcome.TRANSITION_REFUSED,
                            "transition: not allowed in the current state"), result, "the state of the tip decides"),
                    () -> assertEquals(elsewhere, tip(remote.repository(), target), "nothing is saved"));
        }
    }
}
