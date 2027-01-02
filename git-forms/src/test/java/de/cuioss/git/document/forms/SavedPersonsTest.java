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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.savedBy;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.REOPENING;
import static de.cuioss.git.document.forms.IntegrityFixtures.REVIEWER;
import static de.cuioss.git.document.forms.IntegrityFixtures.THIRD;
import static de.cuioss.git.document.forms.IntegrityFixtures.perform;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static de.cuioss.git.document.forms.IntegrityFixtures.submitted;
import static de.cuioss.git.document.forms.IntegrityFixtures.summary;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;


import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Performed;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The list of the persons who saved content since the last version in the status of a document (GDR-FORMS-20) against
 * a {@code git-testing} local remote: who is added, who is not, when the list starts anew, and that a list beyond the
 * bound of the file refuses the save.
 * <p>
 * The pseudonyms, the key of the file and the detail are the contract and kept as literals; ULIDs are generated.
 */
@EnableGeneratorController
@DisplayName("The persons who saved content since the last version (GDR-FORMS-20)")
class SavedPersonsTest {

    @TempDir
    Path temp;

    private static List<String> editors(LocalRemote remote, DocumentKey key) {
        String path = directory(key) + "gdr/status.yaml";
        var status = DocumentStatus.decode(bytes(files(remote.repository(), StoreReferences.target(key)).get(path)),
                path);
        return Objects.requireNonNull(status.value(), () -> "the status is read: " + status.detail()).editors();
    }

    @Test
    @DisplayName("GDR-FORMS-20: a save that changes content adds its performer once; one that only moves the document"
            + " adds nobody; the first content after a version starts the list anew")
    void whoIsListed(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, REOPENING)) {
            submitted(fixture, key);
            var written = editors(remote, key);
            performed(fixture.perform(REVIEWER, ATTESTATION, key, "note", List.of(summary(key, "Noted.\n"))));
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "note", List.of(summary(key, "Noted again.\n"))));
            var both = editors(remote, key);
            performed(perform(fixture, THIRD, key, "rework"));
            var moved = editors(remote, key);
            performed(perform(fixture, THIRD, key, "submit"));
            performed(perform(fixture, THIRD, key, "approve"));
            var finalized = editors(remote, key);
            performed(fixture.perform(THIRD, ATTESTATION, key, "save", List.of(summary(key, "Second.\n"))));

            assertAll(
                    () -> assertEquals(List.of("p-author"), written, "who wrote the document"),
                    () -> assertEquals(List.of("p-author", "p-reviewer"), both, "each once, in the order of their saves"),
                    () -> assertEquals(both, moved, "a transition without content"),
                    () -> assertEquals(both, finalized, "the finalize keeps the list for its version"),
                    () -> assertEquals(List.of("p-third"), editors(remote, key), "the first content after the version"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: a reopening without a change starts the list anew and names nobody")
    void reopenedWithoutContent(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, REOPENING)) {
            submitted(fixture, key);
            performed(perform(fixture, REVIEWER, key, "approve"));

            performed(perform(fixture, THIRD, key, "save"));

            assertEquals(List.of(), editors(remote, key), "nobody saved content since the version");
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: after a finalize that made no version a save keeps the persons whose content no version"
            + " holds")
    void unfinishedFinalizeKeepsTheList(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        // the save of submit and the save of approve are signed, the version commit is not
        var signing = new TestSigning(2);
        try (var fixture = IntegrityFixtures.open(temp, remote, REOPENING, signing)) {
            submitted(fixture, key);
            Result unfinished = perform(fixture, REVIEWER, key, "approve");
            signing.allowEvery();

            performed(fixture.perform(THIRD, ATTESTATION, key, "save", List.of(summary(key, "Reopened.\n"))));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), unfinished.outcome(),
                            "the finalize fails after its save"),
                    () -> assertEquals(List.of("p-author", "p-third"), editors(remote, key), "both are in no version"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-20: a list that does not fit its file refuses the save and drops no name")
    void listBeyondItsBound(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        String path = directory(key) + "gdr/status.yaml";
        try (var fixture = IntegrityFixtures.open(temp, remote, REOPENING)) {
            submitted(fixture, key);
            // the longest list a status holds without one more name of ten characters
            List<String> persons = IntStream.range(0, 5_038).mapToObj("p-%06d"::formatted).toList();
            byte[] full = DocumentStatus.encode(new DocumentStatus.Held(
                    IntegrityFixtures.workflow(REOPENING).units().instanceIn("review"), persons));
            Map<String, byte[]> files = new LinkedHashMap<>();
            files(remote.repository(), target).forEach((name, content) -> files.put(name, bytes(content)));
            files.put(path, full);
            var seeded = savedBy(remote.repository(), target, new Performed("p-author", "note"), files,
                    Objects.requireNonNull(tip(remote.repository(), target)));
            value(fixture.writer().fetch());

            var refused = fixture.perform(REVIEWER, ATTESTATION, key, "note", List.of(summary(key, "One more.\n")));

            assertAll(
                    () -> assertTrue(full.length <= 65_536 && full.length > 65_536 - 15,
                            () -> "a file that takes no further name: " + full.length),
                    () -> assertEquals(IntegrityFixtures.refused(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                            path + ": too large, more than 65536 bytes"), refused, "the file and the rule"),
                    () -> assertEquals(seeded, tip(remote.repository(), target), "nothing saved"));
        }
    }
}
