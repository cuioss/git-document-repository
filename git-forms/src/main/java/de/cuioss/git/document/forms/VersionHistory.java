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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RepositoryOperations.GitCommitInfo;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreResult;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The commits of a document or entry since its last version (GDR-FORMS-20): the commits in the history of a tip that
 * changed a file of its directory and that the highest version of its key does not hold, each with the persons and
 * the transitions its trailers name.
 * <p>
 * The highest version holds a commit when the commit is in the history of the version commit or of the commit its
 * trailer {@value TransitionContext#SOURCE_COMMIT} names, the finalized source commit ({@link CloneReader#contains}).
 * The version commit of a per-document key has the saved tip as a parent, so both name the same commits; the version
 * commit of a numbered key has only {@code main} as its parent, so the trailer names the saved commits. A key without
 * a version has every commit of the history since its last version. The history is read with
 * {@link RepositoryReader#history(Repository, String, String, int)} from the tip, newest first, in pages of
 * {@value Deadlines#FIRST_PAGE} commits that double until a commit the version holds, or the end of the history, is
 * reached.
 */
final class VersionHistory {

    /** The trailer of a save or version commit that names the pseudonym of its author, written by the store. */
    static final String ACTOR = "Actor";

    private final Repository repository;
    private final CloneReader clone;
    private final RepositoryReader reader = new RepositoryReader();

    /**
     * Creates the reader of the history of a clone.
     *
     * @param repository the bare clone of the writer
     * @param clone      its reader
     */
    VersionHistory(Repository repository, CloneReader clone) {
        this.repository = repository;
        this.clone = clone;
    }

    /**
     * Reads the commits of a document or entry since its last version.
     *
     * @param key         the document or entry, whose versions bound the history
     * @param directory   the directory of the document or entry
     * @param tipCommitId the full id of the tip the history is read from, or {@code null} for an absent tip
     * @return {@link FormsOutcome#OK} with the commits, newest first, empty for an absent tip; or the passed-on outcome
     *         of a history that cannot be read
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    FormsResult<List<Saved>> since(DocumentKey key, String directory, @Nullable String tipCommitId) {
        return tipCommitId == null ? FormsResult.ok(List.of()) : since(holding(key), directory, tipCommitId);
    }

    /**
     * Reads the commits of a directory in the history of a tip that given commits do not hold.
     *
     * @param holding     the full ids of the commits whose history bounds the read, as {@link #holding(String)}
     *                    gives them for a version commit; empty for no bound
     * @param directory   the directory of the document or entry
     * @param tipCommitId the full id of the tip the history is read from
     * @return {@link FormsOutcome#OK} with the commits, newest first; or the passed-on outcome of a history that
     *         cannot be read
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    FormsResult<List<Saved>> since(List<String> holding, String directory, String tipCommitId) {
        int limit = Deadlines.FIRST_PAGE;
        while (true) {
            GitResult<List<GitCommitInfo>> history = reader.history(repository, tipCommitId, directory, limit);
            if (!history.isOk()) {
                return FormsResult.passOn(StoreResult.passOn(history));
            }
            List<GitCommitInfo> commits = Objects.requireNonNull(history.value());
            Optional<List<Saved>> saved = untilHeld(commits, holding);
            if (saved.isPresent() || commits.size() < limit || limit > Integer.MAX_VALUE / 2) {
                return FormsResult.ok(saved.orElseGet(() -> all(commits)));
            }
            limit *= 2;
        }
    }

    /** The commits before the first one the version holds, or empty when the page reaches no such commit. */
    private Optional<List<Saved>> untilHeld(List<GitCommitInfo> commits, List<String> holding) {
        List<Saved> saved = new ArrayList<>();
        for (GitCommitInfo changed : commits) {
            if (holding.stream().anyMatch(held -> clone.contains(held, changed.id()))) {
                return Optional.of(saved);
            }
            saved.add(saved(changed.id()));
        }
        return Optional.empty();
    }

    private List<Saved> all(List<GitCommitInfo> commits) {
        return commits.stream().map(changed -> saved(changed.id())).toList();
    }

    private Saved saved(String commitId) {
        return new Saved(commitId, clone.trailerValues(commitId, ACTOR),
                clone.trailerValues(commitId, Attestation.TRANSITION));
    }

    /** The commits whose history the highest version of a key holds: the version commit and its source commits. */
    private List<String> holding(DocumentKey key) {
        return clone.latestVersionTarget(key).map(this::holding).orElseGet(List::of);
    }

    /**
     * The commits whose history a version holds: the version commit and the commits its trailer
     * {@value TransitionContext#SOURCE_COMMIT} names.
     *
     * @param versionCommitId the full id of the version commit, or of a Git tag of it
     * @return the full ids of the commits
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    List<String> holding(String versionCommitId) {
        List<String> holding = new ArrayList<>();
        holding.add(versionCommitId);
        holding.addAll(clone.trailerValues(versionCommitId, TransitionContext.SOURCE_COMMIT));
        return holding;
    }

    /**
     * A commit since the last version.
     *
     * @param commitId    the full id of the commit
     * @param actors      the values of its trailer {@value #ACTOR}, the pseudonym of its author
     * @param transitions the values of its trailer {@code Transition}, the id of the transition that wrote it; empty
     *                    for a commit of a stage operation and for one written outside {@link DocumentTransitions}
     */
    record Saved(String commitId, List<String> actors, List<String> transitions) {
    }
}
