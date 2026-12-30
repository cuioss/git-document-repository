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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.decoded;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.perDocumentDefinition;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.state;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.IndexContributor;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The kind a document records (GDR-FORMS-15): every save writes the id of the kind as {@code gdr.kind} of
 * {@code document.yaml}, and a file that records another kind than the kind of its collection is refused as
 * {@code MALFORMED}, the detail naming no value.
 * <p>
 * The key of the reserved block, the id of the kind of the fixture ({@code item}) and the detail of the refusal are the
 * contract and kept as literals; every file is written through a transition, as a consumer does, but for the file of
 * another kind, which no transition writes.
 */
@DisplayName("The kind a document records (GDR-FORMS-15)")
class RecordedKindTest {

    private static final Caller AUTHOR = TestPersons.caller("p-author");

    private static final String FIELDS = "title: First\nowner: owner\n";

    @TempDir
    Path temp;

    private Fixture open(LocalRemote remote) {
        return DocumentTransitionsTest.open(temp, remote, perDocumentDefinition(TestWorkflow.defaults()),
                new TestSigning(Integer.MAX_VALUE));
    }

    private static GitTreeEdit put(DocumentKey key, String content) {
        return new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE, bytes(content));
    }

    private static Result.Performed performed(Result result) {
        return assertInstanceOf(Result.Performed.class, result,
                () -> "performed: " + result.outcome() + " " + result.detail());
    }

    @Test
    @DisplayName("GDR-FORMS-15: every save writes the id of the kind as gdr.kind; the state lies in the status")
    void everySaveWritesTheKind(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var path = directory(key) + DocumentLayout.DOCUMENT_FILE;
        try (var fixture = open(remote)) {
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of(put(key, FIELDS))));
            var submitted = decoded(remote, target, key).get("gdr");
            var submittedState = state(remote.repository(), target, path);

            performed(fixture.perform(AUTHOR, ATTESTATION, key, "rework", List.of()));

            var reworked = decoded(remote, target, key).get("gdr");
            assertAll(
                    () -> assertEquals(Map.of("kind", "item"), submitted, "the first save"),
                    () -> assertEquals("review", submittedState, "the state of the first save"),
                    () -> assertEquals(Map.of("kind", "item"), reworked, "the next save keeps it"),
                    () -> assertEquals("draft", state(remote.repository(), target, path),
                            "the state of the next save"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-15: a save records the kind in a file that holds none, whatever kind its draft names")
    void saveRecordsTheKindOfTheCollection(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        commit(remote.repository(), StoreReferences.target(key),
                Map.of(directory(key) + DocumentLayout.DOCUMENT_FILE, bytes(FIELDS)), main);
        try (var fixture = open(remote)) {
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit",
                    List.of(put(key, FIELDS + "gdr:\n  kind: forged\n"))));

            assertAll(
                    () -> assertEquals(Map.of("kind", "item"),
                            decoded(remote, StoreReferences.target(key), key).get("gdr"),
                            "the kind of the collection, not the one the draft names"),
                    () -> assertEquals("review", state(remote.repository(), StoreReferences.target(key),
                            directory(key) + DocumentLayout.DOCUMENT_FILE), "the transition is performed"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-15: a file that records another kind than the kind of its collection is MALFORMED")
    void mismatchedRecordedKindRefused(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var path = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var seeded = commit(remote.repository(), StoreReferences.target(key),
                Map.of(path, bytes(FIELDS + "gdr:\n  kind: invoice\n")), main);
        try (var fixture = open(remote)) {
            var result = fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of());

            assertAll(
                    () -> assertInstanceOf(Result.NotPerformed.class, result, "not performed"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), result.outcome(), "MALFORMED"),
                    () -> assertEquals(Optional.of(path + ": gdr.kind: not the kind of the collection"), result.detail(),
                            "the path and the rule, neither the recorded kind nor the kind of the collection"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)), "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-15: a recorded kind that is no string is MALFORMED")
    void recordedKindThatIsNoStringRefused(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var path = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var seeded = commit(remote.repository(), StoreReferences.target(key),
                Map.of(path, bytes(FIELDS + "gdr:\n  kind: 7\n")), main);
        try (var fixture = open(remote)) {
            var result = fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of());

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), result.outcome(), "MALFORMED"),
                    () -> assertEquals(Optional.of(path + ": gdr.kind: not the kind of the collection"), result.detail(),
                            "the path and the rule"),
                    () -> assertEquals(seeded, tip(remote.repository(), StoreReferences.target(key)), "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-15: the index contributor keeps a file that records another kind as unreadable")
    void contributorKeepsAnotherKindAsUnreadable() {
        var key = document();
        var definition = perDocumentDefinition(TestWorkflow.defaults());
        var path = directory(key) + DocumentLayout.DOCUMENT_FILE;
        var own = new IndexContributor.Document(key, StoreReferences.target(key),
                TestWorkflow.stored(path, bytes(FIELDS + "gdr:\n  kind: item\n"), "review"));
        var other = new IndexContributor.Document(key, StoreReferences.target(key),
                TestWorkflow.stored(path, bytes(FIELDS + "gdr:\n  kind: invoice\n"), "review"));

        var contributor = DocumentIndex.contributor(definition);

        assertAll(
                () -> assertEquals(DueSearch.entry("review", Map.of(), Set.of()), contributor.contribute(own),
                        "the kind of the collection"),
                () -> assertEquals(DocumentEntry.unreadable(), contributor.contribute(other), "another kind"));
    }
}
