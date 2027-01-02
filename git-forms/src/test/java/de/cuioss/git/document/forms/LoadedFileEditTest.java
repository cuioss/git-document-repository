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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.blobId;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.bytes;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.commit;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.state;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.submitted;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitions.Change;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.store.Binaries;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A file a user loaded, changed in one field and sends back whole, after another writer saved the same file
 * (GDR-FORMS-5, GDR-STORE-5), against a {@code git-testing} local remote: without the blob id the user loaded the
 * file at, the call succeeds and writes the loaded values back over the other writer's change; with it, the call is
 * a conflict: nothing is saved onto the branch, and the draft of the caller keeps the edit.
 * <p>
 * The titles and owners are the contract of the two cases and kept as literals; ULIDs are generated.
 */
@EnableGeneratorController
@DisplayName("DocumentTransitions, a loaded file sent back whole after another writer's save (GDR-FORMS-5)")
class LoadedFileEditTest {

    @TempDir
    Path temp;

    /** What the user loaded; the other writer then saves another title. */
    private static final byte[] LOADED = data("Loaded title", "owner");

    private static String documentPath(DocumentKey key) {
        return directory(key) + DocumentLayout.DOCUMENT_FILE;
    }

    /** The file of a document with another title, every other key as it is. */
    private static byte[] retitled(String document, String title) {
        var codec = new YamlDocumentCodec(DocumentTransitionsTest.schema());
        Map<String, @Nullable Object> data = new LinkedHashMap<>(value(codec.decode(bytes(document))));
        data.put("title", title);
        return codec.encode(data);
    }

    /** A document the user loaded, and the save of another writer that changes its title afterwards. */
    private static DocumentKey loadedThenChanged(LocalRemote remote, DocumentTransitionsTest.Fixture fixture) {
        var main = seedMain(remote);
        var key = document();
        Map<String, byte[]> loaded = new LinkedHashMap<>();
        loaded.put(documentPath(key), LOADED);
        loaded.put(directory(key) + "narrative/summary.adoc", bytes("A summary.\n"));
        var first = commit(remote.repository(), StoreReferences.target(key), loaded, main);
        Map<String, byte[]> changed = new LinkedHashMap<>(loaded);
        changed.put(documentPath(key), data("Title of the other writer", "owner"));
        commit(remote.repository(), StoreReferences.target(key), changed, first);
        value(fixture.writer().fetch());
        return key;
    }

    @Test
    @DisplayName("GDR-FORMS-5: with the blob id the file was loaded at, the call is a conflict and nothing is lost")
    void withTheLoadedBlobId(@Remote LocalRemote remote) {
        try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.WORKFLOW)) {
            var key = loadedThenChanged(remote, fixture);
            var before = tip(remote.repository(), StoreReferences.target(key));
            var edits = List.<GitTreeEdit>of(
                    new GitTreeEdit.Put(documentPath(key), data("Loaded title", "new owner")));

            var result = fixture.transitions().perform(AUTHOR, ATTESTATION, key, "submit",
                    new Change(edits, Map.of(documentPath(key), blobId(LOADED)), "Transition submit"));

            assertAll(
                    () -> assertEquals(new Result.Conflicting(List.of(documentPath(key))), result,
                            "the file changed since the user loaded it"),
                    () -> assertEquals(before, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"),
                    () -> assertTrue(files(fixture.bareClone(), value(StoreReferences.draft("p-author", key)))
                                    .get(documentPath(key)).contains("owner: new owner"),
                            "the draft of the caller keeps the edit of the call"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: without it the call succeeds and writes the loaded title back over the other writer's")
    void withoutTheLoadedBlobId(@Remote LocalRemote remote) {
        try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.WORKFLOW)) {
            var key = loadedThenChanged(remote, fixture);
            var edits = List.<GitTreeEdit>of(
                    new GitTreeEdit.Put(documentPath(key), data("Loaded title", "new owner")));

            var result = fixture.transitions().perform(AUTHOR, ATTESTATION, key, "submit",
                    Change.of(edits, "Transition submit"));

            var saved = files(remote.repository(), StoreReferences.target(key)).get(documentPath(key));
            assertAll(
                    () -> assertInstanceOf(Result.Performed.class, result,
                            () -> "performed: " + result.outcome() + " " + result.detail()),
                    () -> assertTrue(saved.contains("title: Loaded title"),
                            "the title the user loaded, not the one saved meanwhile"),
                    () -> assertTrue(saved.contains("owner: new owner"), "the change of the call"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a transition without content, with the blob id the file was loaded at, is a conflict")
    void stateAloneWithTheLoadedBlobId(@Remote LocalRemote remote) {
        try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.WORKFLOW)) {
            var key = loadedThenChanged(remote, fixture);
            var before = tip(remote.repository(), StoreReferences.target(key));

            var result = fixture.transitions().perform(AUTHOR, ATTESTATION, key, "submit",
                    new Change(List.of(), Map.of(documentPath(key), blobId(LOADED)), "Transition submit"));

            assertAll(
                    () -> assertEquals(new Result.Conflicting(List.of(documentPath(key))), result,
                            "the file changed since the user loaded it, though the transition leaves it as it is"),
                    () -> assertEquals(before, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a transition that edits another file, with the blob id the file was loaded at, is a"
            + " conflict")
    void otherFileWithTheLoadedBlobId(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.WORKFLOW)) {
            // written by the library, so the file holds its kind and the draft of another file leaves it as it is
            submitted(fixture, key);
            Map<String, String> loaded = files(remote.repository(), target);
            Map<String, byte[]> changed = new LinkedHashMap<>();
            loaded.forEach((path, content) -> changed.put(path, bytes(content)));
            changed.put(documentPath(key),
                    retitled(loaded.get(documentPath(key)), "Title of the other writer"));
            var before = commit(remote.repository(), target, changed, tip(remote.repository(), target));
            value(fixture.writer().fetch());
            var summary = directory(key) + "narrative/summary.adoc";
            var edits = List.<GitTreeEdit>of(new GitTreeEdit.Put(summary, bytes("Another summary.\n")));

            var result = fixture.transitions().perform(AUTHOR, ATTESTATION, key, "rework", new Change(edits,
                    Map.of(documentPath(key), blobId(bytes(loaded.get(documentPath(key))))), "Transition rework"));

            assertAll(
                    () -> assertNotEquals(loaded.get(documentPath(key)),
                            files(remote.repository(), target).get(documentPath(key)),
                            "the other writer changed the file"),
                    () -> assertEquals(new Result.Conflicting(List.of(documentPath(key))), result,
                            "the file changed since the user loaded it, though the draft does not change it"),
                    () -> assertEquals(before, tip(remote.repository(), target), "nothing saved"),
                    () -> assertEquals("Another summary.\n",
                            files(fixture.bareClone(), value(StoreReferences.draft("p-author", key))).get(summary),
                            "the draft of the caller keeps the edit of the call"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a transition without content, with the blob id of the file on the branch, is performed")
    void stateAloneWithTheBlobIdOfTheBranch(@Remote LocalRemote remote) {
        try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.WORKFLOW)) {
            var key = loadedThenChanged(remote, fixture);
            var current = blobId(data("Title of the other writer", "owner"));

            var result = fixture.transitions().perform(AUTHOR, ATTESTATION, key, "submit",
                    new Change(List.of(), Map.of(documentPath(key), current), "Transition submit"));

            assertAll(
                    () -> assertInstanceOf(Result.Performed.class, result,
                            () -> "performed: " + result.outcome() + " " + result.detail()),
                    () -> assertEquals("review",
                            state(remote.repository(), StoreReferences.target(key), documentPath(key)),
                            "the status of the transition"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-4: a transition without content whose expected blob id is no full object id ends MALFORMED")
    void stateAloneWithNoFullId(@Remote LocalRemote remote) {
        try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.WORKFLOW)) {
            var key = loadedThenChanged(remote, fixture);
            var before = tip(remote.repository(), StoreReferences.target(key));

            var result = fixture.transitions().perform(AUTHOR, ATTESTATION, key, "submit",
                    new Change(List.of(), Map.of(documentPath(key), "abc"), "Transition submit"));

            assertAll(
                    () -> assertEquals(new Result.NotPerformed(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                                    "expectedBlobIds: not a full object id"), result,
                            "the detail names the rule, never the value"),
                    () -> assertEquals(before, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-5: a transition without content whose expected path is no path of a repository ends MALFORMED")
    void stateAloneWithNoRepositoryPath(@Remote LocalRemote remote) {
        try (var fixture = IntegrityFixtures.open(temp, remote, IntegrityFixtures.WORKFLOW)) {
            var key = loadedThenChanged(remote, fixture);
            var before = tip(remote.repository(), StoreReferences.target(key));

            var result = fixture.transitions().perform(AUTHOR, ATTESTATION, key, "submit",
                    new Change(List.of(), Map.of("/" + documentPath(key), blobId(data("Loaded", "owner"))),
                            "Transition submit"));

            assertAll(
                    () -> assertEquals(new Result.NotPerformed(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                            Binaries.INVALID_EXPECTED_PATH), result, "the detail names the rule, never the path"),
                    () -> assertEquals(before, tip(remote.repository(), StoreReferences.target(key)),
                            "nothing saved"));
        }
    }
}
