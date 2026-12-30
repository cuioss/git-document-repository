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

import static de.cuioss.git.document.forms.DocumentTransitionsTest.commit;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.stored;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.perform;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static de.cuioss.git.document.forms.IntegrityFixtures.refused;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Objects;


import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The transition a resumed finalize belongs to (GDR-FORMS-5) against a {@code git-testing} local remote: a finalize
 * that fails after its save is resumed only by the transition whose id the commit that entered the state carries in
 * its trailer {@code Transition}; another finalize transition with the same {@code from} and {@code to} does not
 * resume it, and a state a writer outside the transitions saved is not resumed by any.
 * <p>
 * The workflow, the outcome and its detail are the contract and kept as literals; ULIDs are generated.
 */
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("DocumentTransitions, the transition of a resumed finalize (GDR-FORMS-5)")
class FinalizeResumeByTransitionTest {

    /** Two finalize transitions lead from {@code review} to {@code approved}; only {@code approve} needs its right. */
    private static final String TWO_FINALIZES = """
            start draft

            state draft
                link next edit [noop] ()
                    mechanism intermediate-save
                    do doc.perform
                        performed -> draft
                link next submit [noop] ()
                    do doc.perform
                        performed -> review

            state review
                link next approve [noop] ()
                    step-up no
                    do doc.perform
                        performed -> approved
                link next fast-track [noop] ()
                    step-up no
                    do doc.perform
                        performed -> approved

            state approved terminal done success
                finalized
            """;

    @TempDir
    Path temp;

    @Test
    @DisplayName("GDR-FORMS-5: a finalize left unfinished by one transition is not resumed by another with the same"
            + " from and to, and is resumed by its own")
    void resumedOnlyByItsOwnTransition(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        commit(remote.repository(), target,
                stored(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "review"), main);
        // the save of approve is signed, its version commit is not
        var signing = new TestSigning(1);
        try (var fixture = IntegrityFixtures.open(temp, remote, TWO_FINALIZES, signing)) {
            value(fixture.writer().fetch());

            var first = perform(fixture, AUTHOR, key, "approve");
            var saved = tip(remote.repository(), target);
            signing.allowEvery();
            var other = perform(fixture, AUTHOR, key, "fast-track");
            var afterOther = tip(remote.repository(), StoreReferences.version(key, 1));
            var own = performed(perform(fixture, AUTHOR, key, "approve"));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), first.outcome(),
                            "the first finalize fails after its save"),
                    () -> assertTrue(IntegrityFixtures.trailers(remote.repository(), saved)
                            .contains("Transition: approve"), "the save names its transition"),
                    () -> assertEquals(refused(FormsOutcome.TRANSITION_REFUSED,
                            DocumentTransitions.NOT_IN_CURRENT_STATE), other,
                            "the other finalize transition is refused as in a state it does not leave"),
                    () -> assertNull(afterOther, "and finalizes nothing"),
                    () -> assertEquals(1, Objects.requireNonNull(own.version()).number(),
                            "the transition that saved the state resumes its finalize"),
                    () -> assertEquals(saved, tip(remote.repository(), target), "without a second save"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a finalized state saved by a commit that names no transition is not resumed")
    void stateSavedOutsideTheTransitionsIsNotResumed(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var document = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var inReview = commit(remote.repository(), target, stored(document, "First", "owner", "review"), main);
        var approved = commit(remote.repository(), target, stored(document, "First", "owner", "approved"),
                inReview);
        try (var fixture = IntegrityFixtures.open(temp, remote, TWO_FINALIZES)) {
            value(fixture.writer().fetch());

            var result = perform(fixture, AUTHOR, key, "approve");

            assertAll(
                    () -> assertEquals(refused(FormsOutcome.TRANSITION_REFUSED,
                            DocumentTransitions.NOT_IN_CURRENT_STATE), result, "not resumed"),
                    () -> assertEquals(approved, tip(remote.repository(), target), "the branch unchanged"),
                    () -> assertEquals(main, tip(remote.repository(), StoreReferences.MAIN), "main unchanged"),
                    () -> assertNull(tip(remote.repository(), StoreReferences.version(key, 1)), "no version"));
        }
    }
}
