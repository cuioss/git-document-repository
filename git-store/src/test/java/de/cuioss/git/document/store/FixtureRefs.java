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
package de.cuioss.git.document.store;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;


import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.MalformedObjects.TreeCut;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;

/**
 * Names the malformed objects of {@link MalformedObjects} of {@code git-testing}, the one set of malformed shapes, by
 * the references of a store's clone: a forced reference update, and the fetched tip of a branch that every open and
 * fetch of a writer moves the branch to. It writes no shape of its own.
 */
final class FixtureRefs {

    private FixtureRefs() {
    }

    /**
     * Writes a commit whose tree holds one regular file named by an object id, as a notes tree holds a note, cut off
     * inside that entry, onto a reference, forcing it; the reference update parses the commit, not its tree.
     *
     * @param repository the repository
     * @param ref        the reference, for example a notes reference
     * @param annotated  the object id the entry of the tree is named by
     * @param cut        where the tree ends
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId truncatedTreeCommit(Repository repository, String ref, ObjectId annotated, TreeCut cut)
            throws IOException {
        return force(repository, ref,
                MalformedObjects.commit(repository, MalformedObjects.truncatedTree(repository, annotated.name(), cut),
                        "m"));
    }

    /**
     * Writes a commit whose tree holds one regular file of the given name, cut off inside that entry, onto a
     * reference, forcing it.
     *
     * @param repository the repository
     * @param ref        the reference, for example a checkpoint tag or a branch
     * @param name       the name of the entry, for example {@code refs} or the directory of a collection
     * @param message    the message of the commit
     * @param cut        where the tree ends
     * @param parents    the parents of the commit
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId truncatedTreeCommit(Repository repository, String ref, String name, String message, TreeCut cut,
            ObjectId... parents) throws IOException {
        return force(repository, ref, MalformedObjects.commit(repository,
                MalformedObjects.truncatedTree(repository, name, cut), message, parents));
    }

    /**
     * Writes a commit whose whole root tree holds one directory with a tree cut off inside its one entry onto a
     * reference, forcing it.
     *
     * @param repository the repository
     * @param ref        the reference, for example a branch
     * @param directory  the name of the directory
     * @param name       the name of the entry of the truncated tree
     * @param cut        where the tree of the directory ends
     * @param parents    the parents of the commit
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId truncatedDirectoryCommit(Repository repository, String ref, String directory, String name,
            TreeCut cut, ObjectId... parents) throws IOException {
        return force(repository, ref, MalformedObjects.commit(repository,
                MalformedObjects.truncatedDirectoryTree(repository, directory, name, cut), "m", parents));
    }

    /**
     * Writes a commit whose committer time lies beyond {@code Instant.MAX} onto a reference, forcing it; the reference
     * update parses the commit, whose time JGit's commit parse reads as an {@code int} without an exception.
     *
     * @param repository the repository
     * @param ref        the reference
     * @param tree       the tree of the commit
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId committerOutOfRangeCommit(Repository repository, String ref, ObjectId tree) throws IOException {
        return force(repository, ref, MalformedObjects.committerOutOfRangeCommit(repository, tree));
    }

    /**
     * Records an object as the fetched tip of a branch of a writer's clone ({@link StoreReferences#FETCHED_HEADS}), by
     * {@link MalformedObjects#writeLooseRef}: every fetch and open of the writer moves the branch to its fetched tip
     * ({@code BranchHold}), so a tip a test writes into the branch itself stays only when the fetched reference names
     * it too.
     *
     * @param repository the clone, stored in its git directory
     * @param branch     the full name of the branch
     * @param id         the object the fetched reference names
     * @throws IOException if the reference file cannot be written
     */
    static void writeFetchedTip(Repository repository, String branch, ObjectId id) throws IOException {
        MalformedObjects.writeLooseRef(repository,
                StoreReferences.FETCHED_HEADS + branch.substring(StoreReferences.HEADS.length()), id);
    }

    /** Points a reference at an object by a forced update, which parses the object, and returns the object. */
    private static ObjectId force(Repository repository, String ref, ObjectId id) throws IOException {
        RefUpdate update = repository.updateRef(ref);
        update.setNewObjectId(id);
        update.setForceUpdate(true);
        var result = update.update();
        assertTrue(result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED
                || result == RefUpdate.Result.FAST_FORWARD, () -> "the fixture reference is written: " + result);
        return id;
    }
}
