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


import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.DocumentKey;
import org.jspecify.annotations.Nullable;

/**
 * The commits of a document or entry since its last version (GDR-FORMS-20): the commits in the history of a tip that
 * changed a file of its directory and that the highest version of its key does not hold, each with the persons and
 * the transitions its trailers name.
 * <p>
 * A transition that leaves a finalized state is performed right after the version that state made, so for it the
 * commits are read since the version before the highest one: the commits that led to the highest version and those
 * saved after it. A key with one version then has every commit of its history.
 * <p>
 * A version holds a commit when the commit is in the history of the version commit or of the commit its
 * trailer {@value TransitionContext#SOURCE_COMMIT} names, the finalized source commit ({@link CloneReader#contains}).
 * The version commit of a per-document key has the saved tip as a parent, so both name the same commits; the version
 * commit of a numbered key has only {@code main} as its parent, so the trailer names the saved commits. A key without
 * a version has every commit of its history. The history is read with {@link CloneReader#changedContentOutside}, a
 * walk from the tip that leaves out the history of those commits and every commit that changed nothing but files of
 * the reserved directory of the document or entry, which are no content and name no editor, so a commit the version does not hold is listed also
 * behind a newer commit it holds, as a merge can order them. Each listed commit is also checked with
 * {@link CloneReader#contains}, so no commit the version holds is listed, whatever order the walk gives.
 */
final class VersionHistory {

    /** The trailer of a save or version commit that names the pseudonym of its author, written by the store. */
    static final String ACTOR = "Actor";

    private final CloneReader clone;

    /**
     * Creates the reader of the history of a clone.
     *
     * @param clone the reader of the bare clone of the writer
     */
    VersionHistory(CloneReader clone) {
        this.clone = clone;
    }

    /**
     * Reads the commits of a document or entry since its last version, or since the version before it.
     *
     * @param key           the document or entry, whose versions bound the history
     * @param directory     the directory of the document or entry
     * @param tipCommitId   the full id of the tip the history is read from, or {@code null} for an absent tip
     * @param leavesVersion whether the commits are read for a transition that leaves a finalized state, so the version
     *                      before the highest one bounds the history
     * @return the commits, newest first, empty for an absent tip
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    List<Saved> since(DocumentKey key, String directory, @Nullable String tipCommitId, boolean leavesVersion) {
        return tipCommitId == null ? List.of() : since(holding(key, leavesVersion), directory, tipCommitId);
    }

    /**
     * Reads the commits of a directory in the history of a tip that given commits do not hold.
     *
     * @param holding     the full ids of the commits whose history bounds the read, as {@link #holding(String)}
     *                    gives them for a version commit; empty for no bound
     * @param directory   the directory of the document or entry
     * @param tipCommitId the full id of the tip the history is read from
     * @return the commits, newest first
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    List<Saved> since(List<String> holding, String directory, String tipCommitId) {
        return clone.changedContentOutside(tipCommitId, holding, directory).stream()
                .filter(commitId -> holding.stream().noneMatch(held -> clone.contains(held, commitId)))
                .map(this::saved).toList();
    }

    private Saved saved(String commitId) {
        return new Saved(commitId, clone.trailerValues(commitId, ACTOR),
                clone.trailerValues(commitId, Attestation.TRANSITION));
    }

    /**
     * The commits whose history the bounding version of a key holds, the version commit and its source commits: of
     * the highest version, or of the one before it for a transition that leaves a finalized state. Empty for a key
     * without that version.
     */
    private List<String> holding(DocumentKey key, boolean leavesVersion) {
        List<String> versions = clone.versionTargets(key);
        int bounding = versions.size() - (leavesVersion ? 2 : 1);
        return bounding < 0 ? List.of() : holding(versions.get(bounding));
    }

    /**
     * The commits whose history a version holds: the version commit and the commits its trailer
     * {@value TransitionContext#SOURCE_COMMIT} names.
     *
     * @param versionCommitId the full id of the version commit, or of a Git tag of it
     * @return the full ids of the commits
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone, a trailer that names no commit id
     *                                 included
     */
    List<String> holding(String versionCommitId) {
        List<String> holding = new ArrayList<>();
        holding.add(versionCommitId);
        holding.addAll(clone.trailerIds(versionCommitId, TransitionContext.SOURCE_COMMIT));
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
