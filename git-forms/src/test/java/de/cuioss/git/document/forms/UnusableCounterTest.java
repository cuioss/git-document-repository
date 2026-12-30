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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.COLLECTION;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.bytes;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.commit;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.defined;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.numbered;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.schema;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.stored;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.refused;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The counters that give a new entry of a numbered kind no running number (GDR-FORMS-9), against a
 * {@code git-testing} local remote whose collection branch holds a counter file the library did not write: one that
 * is no counter, one that is exhausted, one whose next number needs more digits than the numbering has, and one
 * behind the entries, whose next number names an entry the branch holds. Each refuses the first save of the entry
 * and leaves the branch as it was; without the last refusal the new entry would be written into the directory of
 * the entry that is there.
 * <p>
 * The counter files, the outcome and the details are the contract and kept as literals; ULIDs are generated.
 */
@DisplayName("DocumentTransitions, a counter that gives no running number (GDR-FORMS-9)")
class UnusableCounterTest {

    private static final String COUNTER = COLLECTION + "/.counter";

    private static final String ENTRY = COLLECTION + "/R-001/document.yaml";

    @TempDir
    Path temp;

    static Stream<Arguments> counters() {
        return Stream.of(
                Arguments.of("no counter", "seven\n", ".counter: not one decimal integer without sign or leading zero,"
                        + " followed by one line feed"),
                Arguments.of("exhausted", Long.MAX_VALUE + "\n", COUNTER + ": exhausted"),
                Arguments.of("more digits than the numbering has", "999\n",
                        ".counter: a counter of more than 3 digits, the limit of the numbering"),
                Arguments.of("behind the entries", "0\n", COUNTER + ": behind the entries of the collection"));
    }

    @ParameterizedTest(name = "GDR-FORMS-9: a counter that is {0} refuses the new entry as MALFORMED, the branch"
            + " unchanged")
    @MethodSource("counters")
    void refusesTheNewEntry(String name, String counter, String detail, @Remote LocalRemote remote) {
        var main = seedMain(remote);
        var draft = RunningNumbers.newKey(numbered());
        var branch = StoreReferences.target(draft);
        Map<String, byte[]> held = new LinkedHashMap<>();
        held.put(COUNTER, bytes(counter));
        held.putAll(stored(ENTRY, "The first entry", "owner", "review"));
        var seeded = commit(remote.repository(), branch, held, main);
        var before = DocumentTransitionsTest.files(remote.repository(), branch);
        var definition = defined(numbered(), schema(), IntegrityFixtures.workflow(IntegrityFixtures.WORKFLOW), null);
        try (var fixture = DocumentTransitionsTest.open(temp, remote, definition,
                     new TestSigning(Integer.MAX_VALUE))) {

            var submitted = fixture.perform(AUTHOR, ATTESTATION, draft, "submit", List.of(new GitTreeEdit.Put(
                    COLLECTION + "/" + draft.id() + "/document.yaml", data("A new entry", "owner"))));

            assertAll(
                    () -> assertEquals(refused(new FormsResult.PassedOn(StoreOutcome.MALFORMED), detail), submitted,
                            name),
                    () -> assertEquals(seeded, tip(remote.repository(), branch), "the branch unchanged"),
                    () -> assertEquals(before, DocumentTransitionsTest.files(remote.repository(), branch),
                            "the entry that is there keeps its file"));
        }
    }
}
