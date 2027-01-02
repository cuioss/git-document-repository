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
import de.cuioss.git.document.store.StoreReferences;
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
            start draft

            state draft
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> draft
                link next edit [noop] ()
                    mechanism intermediate-save
                    do doc.perform
                        performed -> draft
                link next submit [noop] ()
                    do doc.perform
                        performed -> review

            state review
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> review
                link next note [noop] ()
                    do doc.perform
                        performed -> review
                link next rework [noop] ()
                    do doc.perform
                        performed -> draft
                link next approve [noop] ()
                    step-up no
                    do doc.perform
                        performed -> approved
                link next release [noop] ()
                    step-up no
                    do doc.perform
                        performed -> released

            state approved
                finalized
                link next revise [noop] ()
                    do doc.perform
                        performed -> draft

            state released terminal done success
                finalized
                frozen
            """;

    /**
     * A workflow whose state {@code review} calls the review the library ships with two approvals: {@code finalize}
     * leads to {@code approved}, which {@code save} reopens into {@code draft}, and {@code withdraw} to {@code draft}.
     */
    static final String REVIEWED = """
            start draft

            state draft
                link next save [noop] ()
                    mechanism save
                    do doc.perform
                        performed -> draft
                link next edit [noop] ()
                    mechanism intermediate-save
                    do doc.perform
                        performed -> draft
                link next submit [noop] ()
                    do doc.perform
                        performed -> review

            state review
                call document.review(approvals = 2)
                    finalized -> approved
                    withdrawn -> draft

            state approved
                finalized
                link next save [noop] ()
                    do doc.reopen
                        reopened -> draft
            """;

    /** {@link #REVIEWED} with one approval. */
    static final String REVIEWED_ONCE = REVIEWED.replace("approvals = 2", "approvals = 1");

    /**
     * {@link #WORKFLOW} whose state {@code approved} is reopened into {@code draft} by {@code save} instead of
     * {@code revise}.
     */
    static final String REOPENING = WORKFLOW.replace("""
                link next revise [noop] ()
                    do doc.perform
                        performed -> draft
            """, """
                link next save [noop] ()
                    do doc.reopen
                        reopened -> draft
            """);

    private IntegrityFixtures() {
    }

    /** The workflow of the body of a unit ({@link TestWorkflow#text}), without stages and deadlines. */
    static TestWorkflow workflow(String body) {
        return TestWorkflow.of(body);
    }

    /**
     * The body of a unit with other clauses of one transition: the lines between its {@code link} and its
     * {@code do} are replaced.
     *
     * @param body       the body of a unit, its transitions written as in {@link #WORKFLOW}
     * @param transition the id of the transition
     * @param clauses    the clauses the transition has afterwards, each without indentation
     */
    static String withClauses(String body, String transition, String... clauses) {
        String link = "    link next " + transition + " [noop] ()\n";
        int start = body.indexOf(link);
        assertTrue(start >= 0, () -> "the body declares the transition " + transition);
        int from = start + link.length();
        int to = body.indexOf("        do doc.perform\n", from);
        var replaced = new StringBuilder(body.substring(0, from));
        for (String clause : clauses) {
            replaced.append("        ").append(clause).append('\n');
        }
        return replaced.append(body.substring(to)).toString();
    }

    static Fixture open(Path temp, LocalRemote remote, String workflow) {
        return open(temp, remote, workflow, new TestSigning(Integer.MAX_VALUE));
    }

    static Fixture open(Path temp, LocalRemote remote, String workflow, TestSigning signing) {
        return DocumentTransitionsTest.open(temp, remote, perDocumentDefinition(workflow(workflow)), signing);
    }

    /**
     * The edits of a complete document with a title: its fields and the fragment the template inserts, a drawn text. A
     * test class that uses it, or {@link #submitted}, carries {@code @EnableGeneratorController}.
     */
    static List<GitTreeEdit> complete(DocumentKey key, String title) {
        return List.of(new GitTreeEdit.Put(directory(key) + DocumentLayout.DOCUMENT_FILE, data(title, "owner")),
                summary(key, UserTexts.fragments().next()));
    }

    /** The fragment of a document as its branch holds it. */
    static String savedSummary(LocalRemote remote, DocumentKey key) {
        return Objects.requireNonNull(DocumentTransitionsTest.files(remote.repository(), StoreReferences.target(key))
                .get(directory(key) + "narrative/summary.adoc"), "the fragment");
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

    /** A verdict, or a finalize, on the revision the tip holds, without edits. */
    static Result onRevision(Fixture fixture, Caller caller, DocumentKey key, String act) {
        return perform(fixture, caller, key, act, DocumentTransitions.Change.of(List.of(), "Review")
                .ofRevision(Objects.requireNonNull(fixture.transitions().revision(key).value(), "a revision").revision()));
    }

    /** An approval and the finalize of the approved revision, both by one person, in {@link #REVIEWED_ONCE}. */
    static Result.Performed approved(Fixture fixture, Caller reviewer, DocumentKey key) {
        performed(onRevision(fixture, reviewer, key, "approve"));
        return performed(onRevision(fixture, reviewer, key, "finalize"));
    }

    /** A document of drawn texts, written and submitted by {@link #AUTHOR}; returns the commit that entered {@code review}. */
    static String submitted(Fixture fixture, DocumentKey key) {
        performed(fixture.perform(AUTHOR, DocumentTransitionsTest.ATTESTATION, key, "edit",
                complete(key, UserTexts.titles().next())));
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
