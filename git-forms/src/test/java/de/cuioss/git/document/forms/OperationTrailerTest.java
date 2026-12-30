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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.ATTESTATION_LINE;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.bytes;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.commit;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.parents;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.perDocumentDefinition;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.storedWith;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.Trailer;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The trailer that names the operation of a commit (GDR-FORMS-5, GDR-STORE-13) against a {@code git-testing} local
 * remote: every save and version commit of a transition carries {@code Transition: <id>} directly after {@code Actor},
 * the commit of a resumed finalize and of the rewrite of a stale output included, every save commit of a stage
 * operation carries {@code Stage: <stage> complete} or {@code Stage: <stage> reopen}, and a draft commit carries
 * neither.
 * <p>
 * The trailers are the contract and kept as literals; ULIDs are generated.
 */
@DisplayName("DocumentTransitions, the trailer of the operation (GDR-FORMS-5)")
class OperationTrailerTest {

    private static final Caller AUTHOR = TestPersons.caller("p-author");

    private static final String ACTOR = "Actor: p-author";

    private static final String EVIDENCE = "Identity-Verification: performed";

    @TempDir
    Path temp;

    private Fixture open(LocalRemote remote, TestWorkflow workflow, TestSigning signing) {
        return DocumentTransitionsTest.open(temp, remote, perDocumentDefinition(workflow), signing);
    }

    private static DocumentTransitions.Result.Performed performed(DocumentTransitions.Result result) {
        return assertInstanceOf(DocumentTransitions.Result.Performed.class, result,
                () -> "performed: " + result.outcome() + " " + result.detail());
    }

    /** The trailers of a commit: the lines of the last paragraph of its message. */
    private static List<String> trailers(Repository repository, @Nullable ObjectId commit) {
        try (RevWalk walk = new RevWalk(repository)) {
            String message = walk.parseCommit(Objects.requireNonNull(commit, "a commit")).getFullMessage().strip();
            return List.of(message.substring(message.lastIndexOf("\n\n") + 2).split("\n"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<GitTreeEdit> complete(DocumentKey key) {
        return List.of(new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE, data("First", "owner")),
                new GitTreeEdit.Put(directory(key) + "narrative/summary.adoc", bytes("A summary.\n")));
    }

    @Test
    @DisplayName("GDR-FORMS-5: an operation the caller wraps its attestation in is replaced by the transition performed")
    void callerOperationIsReplaced(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var forged = Attestation.operation(ATTESTATION, new Trailer(Attestation.TRANSITION, "approve"));
        try (var fixture = open(remote, TestWorkflow.defaults(), new TestSigning(Integer.MAX_VALUE))) {
            performed(fixture.perform(AUTHOR, forged, key, "submit", complete(key)));

            var saved = trailers(remote.repository(), tip(remote.repository(), StoreReferences.target(key)));

            assertEquals(List.of(ACTOR, "Transition: submit", ATTESTATION_LINE), saved,
                    "the transition performed, not the one the caller named");
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a save commit carries Transition after Actor; a draft commit carries no such trailer")
    void saveAndDraft(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = open(remote, TestWorkflow.defaults(), new TestSigning(Integer.MAX_VALUE))) {
            var edited = performed(fixture.perform(AUTHOR, ATTESTATION, key, "edit", complete(key)));
            var drafted = trailers(fixture.bareClone(), ObjectId.fromString(edited.commitId()));
            performed(fixture.perform(AUTHOR, ATTESTATION, key, "submit", List.of()));

            var saved = trailers(remote.repository(), tip(remote.repository(), StoreReferences.target(key)));

            assertAll(
                    () -> assertEquals(List.of(ACTOR, "Transition: submit", ATTESTATION_LINE), saved,
                            "the save commit: the actor, the transition, the attestation"),
                    () -> assertTrue(drafted.stream().noneMatch(line -> line.startsWith("Transition:")
                            || line.startsWith("Stage:")), () -> "a draft commit names no operation: " + drafted));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: the save and the version commit of a finalize both carry Transition")
    void finalizeCommits(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var working = commit(remote.repository(), StoreReferences.target(key),
                storedWith(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "review",
                        Map.of(directory(key) + "narrative/summary.adoc", bytes("A summary.\n"))),
                main);
        try (var fixture = open(remote, TestWorkflow.defaults(), new TestSigning(Integer.MAX_VALUE))) {
            value(fixture.writer().fetch());

            var approved = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));

            var save = tip(remote.repository(), StoreReferences.target(key));
            var version = ObjectId.fromString(approved.commitId());
            assertAll(
                    () -> assertNotEquals(working, save, "the finalize saved the state"),
                    () -> assertEquals(List.of(ACTOR, "Transition: approve", ATTESTATION_LINE, EVIDENCE),
                            trailers(remote.repository(), save), "the save commit of the finalize"),
                    () -> assertEquals(List.of(ACTOR, "Transition: approve", ATTESTATION_LINE, EVIDENCE,
                                    "Source-Commit: " + Objects.requireNonNull(save).name()),
                            trailers(remote.repository(), version), "the version commit, Source-Commit last"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: the version commit of a resumed finalize carries the Transition of the resumed transition")
    void resumedFinalize(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        commit(remote.repository(), StoreReferences.target(key),
                storedWith(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "review",
                        Map.of(directory(key) + "narrative/summary.adoc", bytes("A summary.\n"))),
                main);
        var signing = new TestSigning(1);
        try (var fixture = open(remote, TestWorkflow.defaults(), signing)) {
            value(fixture.writer().fetch());
            var first = fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of());
            var save = tip(remote.repository(), StoreReferences.target(key));
            signing.allowEvery();

            var resumed = performed(fixture.perform(AUTHOR, ATTESTATION, key, "approve", List.of()));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), first.outcome(),
                            "the first finalize refused by the signing key source after its save"),
                    () -> assertEquals(save, tip(remote.repository(), StoreReferences.target(key)),
                            "the resumption saved nothing"),
                    () -> assertEquals(List.of(ACTOR, "Transition: approve", ATTESTATION_LINE, EVIDENCE,
                                    "Source-Commit: " + Objects.requireNonNull(save).name()),
                            trailers(remote.repository(), ObjectId.fromString(resumed.commitId())),
                            "the version commit of the resumed finalize"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: the rewrite of a stale output and its version commit carry the Transition")
    void staleOutputRewrite(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        var target = StoreReferences.target(key);
        var stale = commit(remote.repository(), target,
                storedWith(directory(key) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "approved",
                        Map.of(directory(key) + "narrative/summary.adoc", bytes("A summary.\n"),
                                directory(key) + DocumentLayout.OUTPUT_FILE, bytes("stale\n"))),
                main);
        try (var fixture = open(remote, DocumentTransitionsTest.selfLoopWorkflow(),
                     new TestSigning(Integer.MAX_VALUE))) {
            value(fixture.writer().fetch());

            var republished = performed(fixture.perform(AUTHOR, ATTESTATION, key, "republish", List.of()));

            var rewritten = tip(remote.repository(), target);
            assertAll(
                    () -> assertEquals(List.of(stale), parents(remote.repository(), rewritten), "one rewrite commit"),
                    () -> assertEquals(List.of(ACTOR, "Transition: republish", ATTESTATION_LINE, EVIDENCE),
                            trailers(remote.repository(), rewritten), "the rewrite of the stale output"),
                    () -> assertEquals(List.of(ACTOR, "Transition: republish", ATTESTATION_LINE, EVIDENCE,
                                    "Source-Commit: " + Objects.requireNonNull(rewritten).name()),
                            trailers(remote.repository(), ObjectId.fromString(republished.commitId())),
                            "its version commit"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: the save commits of complete and reopen carry Stage with the stage and the operation")
    void stageOperations(@Remote LocalRemote remote) {
        var key = document();
        StageOperationsTest.seed(remote, key, Map.of("relevant", true), null, null);
        try (var fixture = DocumentTransitionsTest.open(temp, remote, StageOperationsTest.definition(false),
                     new TestSigning(Integer.MAX_VALUE))) {
            value(fixture.writer().fetch());

            performed(fixture.transitions().complete(AUTHOR, ATTESTATION, key, "triage",
                    DocumentTransitions.Change.of(List.of(), "Complete triage")));
            var completed = trailers(remote.repository(), tip(remote.repository(), StoreReferences.target(key)));
            performed(fixture.transitions().reopen(AUTHOR, ATTESTATION, key, "triage",
                    DocumentTransitions.Change.of(List.of(), "Reopen triage")));
            var reopened = trailers(remote.repository(), tip(remote.repository(), StoreReferences.target(key)));

            assertAll(
                    () -> assertEquals(List.of(ACTOR, "Stage: triage complete", ATTESTATION_LINE), completed,
                            "the save commit of complete"),
                    () -> assertEquals(List.of(ACTOR, "Stage: triage reopen", ATTESTATION_LINE), reopened,
                            "the save commit of reopen"));
        }
    }
}
