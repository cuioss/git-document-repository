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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.defined;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.REVIEWER;
import static de.cuioss.git.document.forms.IntegrityFixtures.perform;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A transition ends only at the fault of a branch it uses, {@code main} or the branch of its key (GDR-STORE-26),
 * through {@link DocumentTransitions} over a writer against a {@code git-testing} local remote.
 * <p>
 * The fault is a fetched reference whose file is no reference, which the next fetch of the store finds. The workflow
 * and the outcomes are the contract and kept as literals; the name of the other branch is generated.
 */
@DisplayName("Transitions: a fault ends the calls that use its branch")
class TransitionBranchFaultTest {

    /** A workflow of a numbered kind whose finalize asks for no step-up. */
    private static final String WORKFLOW = """
            initial: draft
            states:
              - draft
              - review
              - { name: approved, finalized: true }
            transitions:
              - { id: submit,  from: draft,  to: review }
              - { id: approve, from: review, to: approved, step-up: false }
            """;

    private static final FormsResult.Outcome FAILED = new FormsResult.PassedOn(
            new StoreResult.PassedOn(GitOutcome.FAILED));

    @TempDir
    Path temp;

    private Fixture numbered(LocalRemote remote) {
        seedMain(remote);
        var fixture = DocumentTransitionsTest.open(temp, remote, defined(DocumentTransitionsTest.numbered(),
                StageOperationsTest.schema(), IntegrityFixtures.workflow(WORKFLOW), null),
                new TestSigning(Integer.MAX_VALUE));
        value(fixture.writer().fetch());
        return fixture;
    }

    /** Makes the fetched reference of a branch of the clone a file that is no reference. */
    private static void damage(Fixture fixture, String branch) throws IOException {
        Path file = fetched(fixture, branch);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "");
    }

    private static Path fetched(Fixture fixture, String branch) {
        return fixture.bareClone().getDirectory().toPath().resolve("refs/fetched/heads")
                .resolve(branch.substring("refs/heads/".length()));
    }

    private static String otherBranch() {
        return "refs/heads/x" + Ulid.next().toLowerCase(Locale.ROOT);
    }

    private static Result submit(Fixture fixture, DocumentKey key) {
        return fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of(new GitTreeEdit.Put(
                DocumentTransitionsTest.numbered().documentCollection().directory() + "/" + key.id() + "/"
                        + DocumentLayout.DOCUMENT_FILE,
                data("First", "owner", null))));
    }

    private static void assertFailedNaming(String branch, Result result, String call) {
        assertAll(call,
                () -> assertEquals(FAILED, result.outcome(), () -> "ends at the fault: " + result),
                () -> assertTrue(result.detail().orElse("").startsWith(branch + ": "),
                        () -> "naming the branch: " + result.detail()));
    }

    /**
     * A key of a numbered kind that names no entry of the clone fetches before it is refused. Without the fetch for
     * named branches that fetch ended at the fault of a branch the entry never reads.
     */
    @Test
    @DisplayName("GDR-STORE-26: the fetch for a key without an entry ends at a fault of main and at none of another"
            + " branch")
    void keyWithoutAnEntry(@Remote LocalRemote remote) throws Exception {
        var key = new DocumentKey(DocumentTransitionsTest.numbered().documentCollection(), "R-002");
        var other = otherBranch();
        try (var fixture = numbered(remote)) {
            var without = submit(fixture, key);
            damage(fixture, other);

            var fetched = fixture.writer().fetch();
            var besideTheFault = submit(fixture, key);
            damage(fixture, StoreReferences.MAIN);
            var atTheFault = submit(fixture, key);

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)),
                            without.outcome(), () -> "the control without a fault: " + without),
                    () -> assertTrue(String.valueOf(fetched.detail()).startsWith(other + ": "),
                            () -> "the control: the fetch of every branch ends at the other branch: " + fetched),
                    () -> assertEquals(List.of(without.outcome(), without.detail()),
                            List.of(besideTheFault.outcome(), besideTheFault.detail()),
                            "the call ends as without the fault"),
                    () -> assertFailedNaming(StoreReferences.MAIN, atTheFault, "a fault of main"));
        }
    }

    /**
     * A finalize whose state was saved and whose version is missing is resumed by the next call, which fetches
     * before it locates the version. Without the fetch for named branches that fetch ended at the fault of a branch
     * the finalize never reads.
     */
    @Test
    @DisplayName("GDR-STORE-26: a resumed finalize ends at a fault of main and at none of another branch")
    void resumedFinalizeOfAnEntry(@Remote LocalRemote remote) throws Exception {
        var other = otherBranch();
        try (var fixture = numbered(remote)) {
            var key = performed(submit(fixture, RunningNumbers.newKey(DocumentTransitionsTest.numbered()))).key();
            var submitted = tip(remote.repository(), StoreReferences.target(key));
            damage(fixture, StoreReferences.MAIN);
            var interrupted = perform(fixture, REVIEWER, key, "approve");
            var approved = tip(remote.repository(), StoreReferences.target(key));

            var atTheFault = perform(fixture, REVIEWER, key, "approve");
            Files.delete(fetched(fixture, StoreReferences.MAIN));
            damage(fixture, other);
            var fetched = fixture.writer().fetch();
            var besideTheFault = perform(fixture, REVIEWER, key, "approve");

            assertAll(
                    () -> assertFailedNaming(StoreReferences.MAIN, interrupted, "the finalize that is interrupted"),
                    () -> assertNotEquals(submitted, approved, "which saved its state, so the next call resumes it"),
                    () -> assertFailedNaming(StoreReferences.MAIN, atTheFault, "the resumed finalize at main"),
                    () -> assertTrue(String.valueOf(fetched.detail()).startsWith(other + ": "),
                            () -> "the control: the fetch of every branch ends at the other branch: " + fetched),
                    () -> assertEquals(1, Objects.requireNonNull(performed(besideTheFault).version()).number(),
                            () -> "the resumed finalize beside the fault writes the first version: "
                                    + besideTheFault));
        }
    }
}
