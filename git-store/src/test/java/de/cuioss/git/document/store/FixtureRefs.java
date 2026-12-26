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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;


import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.MalformedObjects.TreeCut;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;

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
     * Writes a commit whose tree holds one directory with one file onto a branch of a clone and its fetched reference,
     * every object loose, so {@link #breakTree} can damage the tree of the directory later.
     *
     * @param clone     the clone
     * @param branch    the full name of the branch
     * @param directory the name of the directory
     * @param name      the name of its file
     * @param parents   the parents of the commit
     * @return the id of the tree of the directory
     * @throws IOException if the clone cannot be written
     */
    static ObjectId directoryTip(Repository clone, String branch, String directory, String name, ObjectId... parents)
            throws IOException {
        ObjectId below;
        ObjectId tip;
        try (ObjectInserter inserter = clone.newObjectInserter()) {
            var files = new TreeFormatter();
            files.append(name, FileMode.REGULAR_FILE, inserter.insert(Constants.OBJ_BLOB, name.getBytes(UTF_8)));
            below = inserter.insert(files);
            var root = new TreeFormatter();
            root.append(directory, FileMode.TREE, below);
            tip = inserter.insert(root);
            inserter.flush();
        }
        writeFetchedTip(clone, branch, force(clone, branch, MalformedObjects.commit(clone, tip, "m", parents)));
        return below;
    }

    /**
     * Damages a tree of a clone on disk: its loose object holds a tree cut off inside its one entry from now on. JGit
     * 8.0.0 {@code UnpackedObject.open} does not compare the content with the id.
     *
     * @param gitDir the clone
     * @param tree   the tree, a loose object
     * @param name   the name of the entry
     * @param cut    where the tree ends
     * @throws UncheckedIOException if the clone cannot be written
     */
    static void breakTree(Path gitDir, ObjectId tree, String name, TreeCut cut) {
        try (Repository clone = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true).build()) {
            Files.copy(loose(gitDir, MalformedObjects.truncatedTree(clone, name, cut)), loose(gitDir, tree),
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Path loose(Path gitDir, ObjectId id) {
        return gitDir.resolve("objects").resolve(id.name().substring(0, 2)).resolve(id.name().substring(2));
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

    /**
     * Writes a version as a finalize leaves it: a commit on {@code main} whose subject names the document and the
     * number of the tag, and the tag on it. A further commit follows it on {@code main}, so the tip of {@code main}
     * is no version commit.
     *
     * @param repository the repository
     * @param tag        the full name of the version tag
     * @param time       the author and committer time of the version commit
     * @return the id of the version commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId versionCommit(Repository repository, String tag, Instant time) throws IOException {
        String name = tag.substring(StoreReferences.GIT_TAGS.length());
        int number = name.lastIndexOf('/');
        String subject = "Finalize " + name.substring(0, number) + " " + name.substring(number + 1);
        Ref main = repository.exactRef(StoreReferences.MAIN);
        ObjectId[] parents = main == null ? new ObjectId[0] : new ObjectId[]{main.getObjectId()};
        Instant tipTime = time;
        if (main != null) {
            try (RevWalk walk = new RevWalk(repository)) {
                tipTime = Instant.ofEpochSecond(walk.parseCommit(main.getObjectId()).getCommitTime());
            }
        }
        ObjectId version = plainCommit(repository, subject + "\n", time, parents);
        force(repository, StoreReferences.MAIN, plainCommit(repository, "after\n", tipTime, version));
        return force(repository, tag, version);
    }

    private static ObjectId plainCommit(Repository repository, String message, Instant time, ObjectId... parents)
            throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append("f" + UUID.randomUUID(), FileMode.REGULAR_FILE,
                    inserter.insert(Constants.OBJ_BLOB, UUID.randomUUID().toString().getBytes(UTF_8)));
            var commit = new CommitBuilder();
            var ident = new PersonIdent("fixture", "", time, ZoneOffset.UTC);
            commit.setTreeId(inserter.insert(tree));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(message);
            var id = inserter.insert(commit);
            inserter.flush();
            return id;
        }
    }

    /**
     * Writes a version commit whose committer seconds are {@link MalformedObjects#OUT_OF_RANGE_SECONDS} as the tip of
     * {@code main}, with the subject the tag names, and the tag on it.
     *
     * @param repository the repository
     * @param tag        the full name of the version tag
     * @return the id of the version commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId committerOutOfRangeVersion(Repository repository, String tag) throws IOException {
        String name = tag.substring(StoreReferences.GIT_TAGS.length());
        int number = name.lastIndexOf('/');
        Ref main = repository.exactRef(StoreReferences.MAIN);
        try (ObjectInserter inserter = repository.newObjectInserter(); RevWalk walk = new RevWalk(repository)) {
            var commit = new CommitBuilder();
            commit.setTreeId(walk.parseCommit(main.getObjectId()).getTree());
            commit.setParentId(main.getObjectId());
            commit.setAuthor(MalformedObjects.builtAt("fixture"));
            commit.setCommitter(MalformedObjects.builtAt("fixture"));
            commit.setMessage("Finalize " + name.substring(0, number) + " " + name.substring(number + 1) + "\n");
            ObjectId version = inserter.insert(Constants.OBJ_COMMIT, MalformedObjects.withCommitterOutOfRange(commit));
            inserter.flush();
            force(repository, StoreReferences.MAIN, version);
            return force(repository, tag, version);
        }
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
