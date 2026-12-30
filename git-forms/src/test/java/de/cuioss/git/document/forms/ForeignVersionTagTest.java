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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.REVIEWER;
import static de.cuioss.git.document.forms.IntegrityFixtures.perform;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static de.cuioss.git.document.forms.IntegrityFixtures.refused;
import static de.cuioss.git.document.forms.PlacedFixtures.ALIAS;
import static de.cuioss.git.document.forms.PlacedFixtures.PATH;
import static de.cuioss.git.document.forms.PlacedFixtures.gitDir;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.forms.PlacedFixtures.Ran;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.store.VerifyAnchors;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A version tag another writer than the store pushed (GDR-STORE-6, GDR-FORMS-20), against a {@code git-testing}
 * local remote whose alias has a path: a tag {@code refs/tags/<collection>/<id>/v<n>} on the commit of a submit is no
 * version, so it bounds no four-eyes rule, the main classes report it, and the next finalize takes the next free
 * number.
 * <p>
 * The workflow, the outcome, its detail and the lines of the main classes are the contract and kept as literals;
 * ULIDs are generated.
 */
@DisplayName("A version tag the store did not write (GDR-STORE-6, GDR-FORMS-20)")
class ForeignVersionTagTest {

    private static final Result SAME_PERSON = refused(FormsOutcome.SAME_PERSON,
            "distinct-from: the performer wrote a commit the transition names");

    @TempDir
    Path temp;

    /** Writes and submits a document, or submits a new entry, as the author; the result of the submit. */
    static Result.Performed submitted(Fixture fixture, Kind kind) {
        DocumentKey key = kind.isNumbered() ? RunningNumbers.newKey(kind)
                : new DocumentKey(kind.documentCollection(), Ulid.next());
        String directory = kind.documentCollection().directory() + "/" + key.id() + "/";
        List<GitTreeEdit> edits = new ArrayList<>();
        edits.add(new GitTreeEdit.Put(directory + DocumentLayout.DOCUMENT_FILE, data("First", "owner")));
        if (kind.isNumbered()) {
            return performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", edits));
        }
        edits.add(new GitTreeEdit.Put(directory + "narrative/summary.adoc", bytes("A summary.\n")));
        performed(fixture.perform(AUTHOR, ATTESTATION, key, "edit", edits));
        return performed(perform(fixture, AUTHOR, key, "submit"));
    }

    /** A file of anchor allowed signers with one key, which signed no proof. */
    private String anchorSigners() throws Exception {
        return Files.writeString(temp.resolve("anchor-signers"), "anchor namespaces=\"git-document-anchor\" "
                + value(new TestSigning(Integer.MAX_VALUE).publicKey("anchor")) + "\n").toString();
    }

    @ParameterizedTest(name = "an entry of a numbered kind: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-FORMS-20, GDR-STORE-6: a tag pushed onto the submit commit bounds no rule, is reported by"
            + " VerifyFourEyes and VerifyAnchors, and the next finalize takes the next free number")
    void pushedTagOnTheSubmitCommit(boolean numbered, @Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        Kind kind = PlacedFixtures.placed(numbered);
        String ruled = PlacedFixtures.configuration(temp, "ruled", kind, FourEyesTest.DISTINCT);
        String signers = anchorSigners();
        try (var fixture = PlacedFixtures.open(temp, remote, kind,
                     IntegrityFixtures.workflow(FourEyesTest.DISTINCT))) {
            var submit = submitted(fixture, kind);
            DocumentKey key = submit.key();
            String foreign = StoreReferences.version(key, 1);
            PlacedFixtures.pushed(remote, foreign, submit.commitId());
            value(fixture.writer().fetch());

            var approvedBySubmitter = perform(fixture, AUTHOR, key, "approve");
            var releasedByEditor = perform(fixture, AUTHOR, key, "release");
            var fourEyes = PlacedFixtures.fourEyes(PathOption.NAME, PATH, gitDir(remote), ruled, ALIAS);
            var anchors = PlacedFixtures.run(
                    (out, err) -> VerifyAnchors.run(new String[]{gitDir(remote), signers}, out, err));
            var approvedByAnother = perform(fixture, REVIEWER, key, "approve");
            var afterTheVersion = PlacedFixtures.fourEyes(PathOption.NAME, PATH, gitDir(remote), ruled, ALIAS);

            String reported = foreign + " " + submit.commitId() + " NOT_A_VERSION";
            assertAll(
                    () -> assertEquals(SAME_PERSON, approvedBySubmitter, "the submit still counts for its author"),
                    () -> assertEquals(SAME_PERSON, releasedByEditor, "and so does the author as an editor"),
                    () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(reported),
                                    List.of(VerifyFourEyes.NO_VERSION)), fourEyes,
                            "VerifyFourEyes reports the tag, says that it found no version and exits 1"),
                    () -> assertEquals(VerifyAnchors.FINDINGS, anchors.code(), "VerifyAnchors exits 1"),
                    () -> assertTrue(anchors.out().contains("NOT_A_VERSION " + submit.commitId() + " " + foreign),
                            () -> "VerifyAnchors reports the tag: " + anchors.out()),
                    () -> assertEquals(2, Objects.requireNonNull(performed(approvedByAnother).version()).number(),
                            "the next finalize takes the next free number"),
                    () -> assertEquals(tip(remote.repository(), StoreReferences.MAIN),
                            tip(remote.repository(), StoreReferences.version(key, 2)),
                            "and its tag is at the version commit on main"),
                    () -> assertEquals(new Ran(VerifyFourEyes.SAME_PERSON, List.of(reported), List.of()),
                            afterTheVersion, "the version another person approved breaks no rule; the tag stays"
                            + " reported"));
        }
    }
}
