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
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;


import de.cuioss.git.document.forms.VersionHistory.Saved;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The commits of a directory that a version does not hold (GDR-FORMS-20): the history of a tip without the history of
 * the commits the version holds, also where a merge brings both together and the commit the version holds is the
 * newer one.
 * <p>
 * The directory and the order of the commit times are the contract and kept as literals.
 */
@DisplayName("VersionHistory (GDR-FORMS-20)")
class VersionHistoryTest {

    private static final String DIRECTORY = "items/A";

    private static final Instant START = Instant.parse("2026-03-10T08:00:00Z");

    /** Writes a commit that changes the directory, with a commit time of so many hours after the start. */
    private static ObjectId commitAt(Repository repository, int hours, ObjectId... parents) {
        var ident = new PersonIdent("fixture", "", START.plus(Duration.ofHours(hours)), ZoneOffset.UTC);
        return commit(repository, "refs/heads/fixture-" + hours, ident,
                Map.of(DIRECTORY + "/" + DocumentLayout.DOCUMENT_FILE, bytes("title: at " + hours + "\n")), parents);
    }

    private static List<String> ids(List<Saved> read) {
        return read.stream().map(Saved::commitId).toList();
    }

    @Test
    @DisplayName("a version commit whose trailer Source-Commit names no commit id is a read failure")
    void sourceCommitThatIsNoId(@Remote LocalRemote remote) {
        Repository repository = remote.repository();
        // the second line of the transition is one more trailer of the commit
        String version = DocumentTransitionsTest.savedBy(repository, "refs/heads/fixture-version",
                new DocumentTransitionsTest.Performed("p-fixture", "release\nSource-Commit: not-an-id"),
                Map.of(DIRECTORY + "/" + DocumentLayout.DOCUMENT_FILE, bytes("title: A\n"))).name();
        var history = new VersionHistory(new CloneReader(repository));

        var failure = assertThrows(CloneReader.ReadFailure.class, () -> history.holding(version));

        assertInstanceOf(CorruptObjectException.class, failure.getCause(), "the cause names the kind of failure");
    }

    @Test
    @DisplayName("a commit the version does not hold is read also behind a newer commit the version holds")
    void mergeOfAHeldAndAnUnheldCommit(@Remote LocalRemote remote) {
        Repository repository = remote.repository();
        var root = commitAt(repository, 0);
        var unheld = commitAt(repository, 1, root);
        var held = commitAt(repository, 3, root);
        var merge = commitAt(repository, 4, held, unheld);
        var history = new VersionHistory(new CloneReader(repository));

        var sinceTheVersion = history.since(List.of(held.name()), DIRECTORY, merge.name());
        var whole = history.since(List.of(), DIRECTORY, merge.name());
        var nothingNew = history.since(List.of(merge.name()), DIRECTORY, merge.name());

        assertAll(
                () -> assertEquals(List.of(merge.name(), unheld.name()), ids(sinceTheVersion),
                        "the merge and its parent outside the version, which is older than the parent inside"),
                () -> assertEquals(List.of(merge.name(), held.name(), unheld.name(), root.name()), ids(whole),
                        "without a version every commit, newest first"),
                () -> assertEquals(List.of(), ids(nothingNew), "a tip the version holds"));
    }
}
