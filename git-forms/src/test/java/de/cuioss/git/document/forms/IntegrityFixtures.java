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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.data;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.perDocumentDefinition;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.testing.LocalRemote;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * What the tests of the workflow integrity rules share (GDR-FORMS-17 to GDR-FORMS-20): one workflow with a frozen
 * state, three callers, and the calls of a transition.
 */
final class IntegrityFixtures {

    /** The author of a document. */
    static final Caller AUTHOR = TestPersons.caller("p-author");

    /** A second person, who reviews. */
    static final Caller REVIEWER = TestPersons.caller("p-reviewer");

    /** A third person, who neither wrote nor submitted. */
    static final Caller THIRD = TestPersons.caller("p-third");

    /**
     * A workflow with a finalized state that may be revised and one that is frozen: {@code note} saves without
     * leaving {@code review}, {@code approve} finalizes into {@code approved}, {@code release} into the frozen
     * {@code released}.
     */
    static final String WORKFLOW = """
            initial: draft
            states:
              - draft
              - review
              - { name: approved, finalized: true }
              - { name: released, finalized: true, frozen: true }
            transitions:
              - { id: edit,    from: draft,    to: draft, mechanism: intermediate-save }
              - { id: submit,  from: draft,    to: review }
              - { id: note,    from: review,   to: review }
              - { id: rework,  from: review,   to: draft }
              - { id: approve, from: review,   to: approved, step-up: false }
              - { id: release, from: review,   to: released, step-up: false }
              - { id: revise,  from: approved, to: draft }
            """;

    private IntegrityFixtures() {
    }

    static Workflow workflow(String text) {
        var parsed = Workflow.parse("workflows/integrity.yaml", bytes(text));
        assertTrue(parsed.isOk(), () -> "the workflow is read: " + parsed.detail());
        return Objects.requireNonNull(parsed.value());
    }

    static Fixture open(Path temp, LocalRemote remote, String workflow) {
        return open(temp, remote, workflow, new TestSigning(Integer.MAX_VALUE));
    }

    static Fixture open(Path temp, LocalRemote remote, String workflow, TestSigning signing) {
        return DocumentTransitionsTest.open(temp, remote, perDocumentDefinition(workflow(workflow)), signing);
    }

    /** The edits of a complete document with a title: its fields and the fragment the template inserts. */
    static List<GitTreeEdit> complete(DocumentKey key, String title) {
        return List.of(new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE, data(title, "owner", null)),
                summary(key, "A summary.\n"));
    }

    /** The edit of the fragment of a document, which leaves its fields. */
    static GitTreeEdit summary(DocumentKey key, String text) {
        return new GitTreeEdit.Put(directory(key) + "narrative/summary.adoc", bytes(text));
    }

    /** Performs a transition without edits. */
    static Result perform(Fixture fixture, Caller caller, DocumentKey key, String transition) {
        return fixture.perform(caller, DocumentTransitionsTest.ATTESTATION, key, transition, List.of());
    }

    /** Performs a transition with a change. */
    static Result perform(Fixture fixture, Caller caller, DocumentKey key, String transition,
            DocumentTransitions.Change change) {
        return fixture.transitions().perform(caller, DocumentTransitionsTest.ATTESTATION, key, transition, change);
    }

    /** A document written and submitted by {@link #AUTHOR}; returns the commit that entered {@code review}. */
    static String submitted(Fixture fixture, DocumentKey key) {
        performed(fixture.perform(AUTHOR, DocumentTransitionsTest.ATTESTATION, key, "edit", complete(key, "First")));
        return performed(perform(fixture, AUTHOR, key, "submit")).commitId();
    }

    static Result.Performed performed(Result result) {
        return assertInstanceOf(Result.Performed.class, result,
                () -> "performed: " + result.outcome() + " " + result.detail());
    }

    static Result refused(FormsResult.Outcome outcome, String detail) {
        return new Result.NotPerformed(outcome, detail);
    }

    /** The trailers of a commit: the lines of the last paragraph of its message. */
    static List<String> trailers(Repository repository, @Nullable ObjectId commit) {
        try (RevWalk walk = new RevWalk(repository)) {
            String message = walk.parseCommit(Objects.requireNonNull(commit, "a commit")).getFullMessage().strip();
            return List.of(message.substring(message.lastIndexOf("\n\n") + 2).split("\n"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
