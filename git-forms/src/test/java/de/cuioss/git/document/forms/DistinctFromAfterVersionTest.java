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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.REVIEWER;
import static de.cuioss.git.document.forms.IntegrityFixtures.THIRD;
import static de.cuioss.git.document.forms.IntegrityFixtures.complete;
import static de.cuioss.git.document.forms.IntegrityFixtures.perform;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static de.cuioss.git.document.forms.IntegrityFixtures.refused;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Objects;


import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The rule {@code distinct-from} on a transition that leaves a finalized state (GDR-FORMS-20), with the workflow of
 * ADR 0016 against a {@code git-testing} local remote: the state has just made a version, so the rule reads the
 * commits since the version before it, and the persons who wrote, submitted and finalized that version do not
 * perform the transition.
 * <p>
 * The workflow, the outcome and its detail are the contract and kept as literals; ULIDs are generated.
 */
@DisplayName("DocumentTransitions, distinct-from on a transition out of a finalized state (GDR-FORMS-20)")
class DistinctFromAfterVersionTest {

    /** The workflow of ADR 0016, section "Rules that hold for every writer". */
    static final String ADR_0016 = """
            reopen-on-save draft
            start draft

            state draft
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> draft
                link next submit [noop] ()
                    do doc.perform
                        performed -> in-review

            state in-review
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> in-review
                link next approve [noop] ()
                    distinct-from submit
                    do doc.perform
                        performed -> approved

            state approved
                finalized
                link next publish [noop] ()
                    distinct-from editors
                    do doc.perform
                        performed -> published

            state published terminal done success
                finalized
                frozen
            """;

    private static final Result SAME_PERSON = refused(FormsOutcome.SAME_PERSON,
            "distinct-from: the performer wrote a commit the transition names");

    @TempDir
    Path temp;

    private static boolean reported(DocumentTransitionsTest.Fixture fixture, Caller caller, DocumentKey key) {
        return Objects.requireNonNull(fixture.transitions().possible(caller, key).value()).transitions().stream()
                .filter(entry -> "publish".equals(entry.id())).findFirst().orElseThrow()
                .reason() == PossibleTransitions.Reason.PERFORMER_EXCLUDED;
    }

    @Test
    @DisplayName("GDR-FORMS-20: after another person's approval the author does not publish, nor does the approver;"
            + " a third person does")
    void authorDoesNotPublishTheApprovedVersion(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, ADR_0016)) {
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", complete(key, "First")));
            var ownApproval = perform(fixture, AUTHOR, key, "approve");
            var approved = performed(perform(fixture, REVIEWER, key, "approve"));
            var saved = tip(remote.repository(), StoreReferences.target(key));

            boolean reportedToAuthor = reported(fixture, AUTHOR, key);
            boolean reportedToThird = reported(fixture, THIRD, key);
            var byAuthor = perform(fixture, AUTHOR, key, "publish");
            var byApprover = perform(fixture, REVIEWER, key, "publish");
            var unchanged = tip(remote.repository(), StoreReferences.target(key));
            var noSecondVersion = tip(remote.repository(), StoreReferences.version(key, 2));
            var byThird = perform(fixture, THIRD, key, "publish");

            assertAll(
                    () -> assertEquals(SAME_PERSON, ownApproval, "the author does not approve"),
                    () -> assertEquals(1, Objects.requireNonNull(approved.version()).number(),
                            "another person approves, which makes the first version"),
                    () -> assertEquals(SAME_PERSON, byAuthor,
                            "the author wrote and submitted the version the state made"),
                    () -> assertTrue(reportedToAuthor, "reported to the author by the query"),
                    () -> assertFalse(reportedToThird, "not reported to a third person"),
                    () -> assertEquals(SAME_PERSON, byApprover, "the approver saved the commit that entered the state"),
                    () -> assertEquals(saved, unchanged, "nothing saved by the refused calls"),
                    () -> assertNull(noSecondVersion, "and no version made"),
                    () -> assertEquals(2, Objects.requireNonNull(performed(byThird).version()).number(),
                            "a person who saved nothing since the version before publishes"));
        }
    }
}
