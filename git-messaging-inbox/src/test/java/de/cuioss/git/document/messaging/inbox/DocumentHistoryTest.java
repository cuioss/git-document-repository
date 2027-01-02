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
package de.cuioss.git.document.messaging.inbox;

import static de.cuioss.git.document.messaging.inbox.DocumentFixtures.*;
import static de.cuioss.git.document.messaging.inbox.InboxFixtures.*;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;


import de.cuioss.git.document.forms.Deadline;
import de.cuioss.git.document.forms.DocumentEntry;
import de.cuioss.git.document.forms.DocumentIndex;
import de.cuioss.git.document.messaging.inbox.DocumentFixtures.Versions;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The versions of a document a due notification is dated by, where a search cannot place them (GDR-INBOX-7). */
@EnableGeneratorController
@DisplayName("The history of a document (GDR-INBOX-7)")
class DocumentHistoryTest {

    private static final Duration DAY = Duration.ofDays(1);

    private static final String PAST = "answer-by: \"2026-11-01\"";

    private final WorkflowDocuments.Entries notes = new WorkflowDocuments.Entries(notes(),
            DocumentIndex.contributor(notes()));

    private static Deadline answerBy() {
        return notes().stages().deadlines().get(2);
    }

    private static DocumentEntry draft(String date) {
        return new DocumentEntry(DRAFT, null, Map.of(), Map.of("answer-by", date), Set.of(1), Set.of(), null,
                List.of());
    }

    private DocumentHistory history(LocalRemote remote, Versions versions) throws Exception {
        return new DocumentHistory(remote.repository(), notes, versions.key(),
                remote.repository().resolve(StoreReferences.target(versions.key())).name());
    }

    @Test
    @DisplayName("GDR-INBOX-7: a version saved after the search is skipped, and the run of the searched one is dated")
    void skipsNewerVersions(@Remote LocalRemote remote) throws Exception {
        var note = new Versions(remote, notes()).save(START, content(DRAFT))
                .save(START.plus(DAY), content(DRAFT, PAST)).save(START.plus(DAY).plus(DAY), content(CLOSED, PAST));

        var since = history(remote, note).carriedSince(draft("2026-11-01"), answerBy());

        assertEquals(StoreResult.ok(START.plus(DAY)), since);
    }

    @Test
    @DisplayName("GDR-INBOX-7: a removal ends the run, so a document written again counts anew")
    void endsTheRunAtARemoval(@Remote LocalRemote remote) throws Exception {
        var note = new Versions(remote, notes()).save(START, content(DRAFT, PAST));
        var branch = StoreReferences.target(note.key());
        var removed = commit(remote.repository(), branch, Map.of("other", bytes("other")), START.plus(DAY),
                remote.repository().resolve(branch));
        commit(remote.repository(), branch, Map.of("notes/" + note.key().id() + "/document.yaml",
                bytes(content(DRAFT, PAST).text())), START.plus(DAY).plus(DAY), removed);

        var since = history(remote, note).carriedSince(draft("2026-11-01"), answerBy());

        assertEquals(StoreResult.ok(START.plus(DAY).plus(DAY)), since);
    }

    /** The index tells such a file without its content, and the history reads a version as the index did. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("GDR-INBOX-7: a version whose file is a symbolic link or larger than 16 MiB is passed over and ends no run")
    void passesOverAVersionThatIsNotHandedOver(boolean link, @Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var note = new Versions(remote, notes()).save(START, content(DRAFT, PAST));
        var branch = StoreReferences.target(note.key());
        try (var inserter = repository.newObjectInserter()) {
            var blob = inserter.insert(Constants.OBJ_BLOB, link ? bytes("other") : new byte[16 * 1024 * 1024 + 1]);
            inserter.flush();
            var document = MalformedObjects.rawModeTree(repository, "document.yaml",
                    (link ? FileMode.SYMLINK : FileMode.REGULAR_FILE).getBits(), blob);
            var directory = MalformedObjects.rawModeTree(repository, note.key().id(), FileMode.TREE.getBits(), document);
            var root = MalformedObjects.rawModeTree(repository, "notes", FileMode.TREE.getBits(), directory);
            MalformedObjects.writeLooseRef(repository, branch, MalformedObjects.commit(repository, root, "fixture",
                    repository.resolve(branch)));
        }
        commit(repository, branch, Map.of("notes/" + note.key().id() + "/document.yaml",
                bytes(content(DRAFT, PAST).text())), START.plus(DAY), repository.resolve(branch));

        var since = history(remote, note).carriedSince(draft("2026-11-01"), answerBy());

        assertEquals(StoreResult.ok(START), since);
    }

    @Test
    @DisplayName("GDR-INBOX-7: a history without the searched version and a commit the clone lacks are UNAVAILABLE")
    void isUnavailableWithoutTheVersion(@Remote LocalRemote remote) throws Exception {
        var note = new Versions(remote, notes()).save(START, content(DRAFT, PAST));
        var unavailable = StoreResult.of(StoreOutcome.UNAVAILABLE,
                "documents: notes/" + note.key().id() + ": the history cannot be read");

        assertAll(
                () -> assertEquals(unavailable,
                        history(remote, note).carriedSince(draft("2026-10-01"), answerBy())),
                () -> assertEquals(unavailable, new DocumentHistory(remote.repository(), notes, note.key(),
                        ObjectId.zeroId().name()).carriedSince(draft("2026-11-01"), answerBy())));
    }
}
