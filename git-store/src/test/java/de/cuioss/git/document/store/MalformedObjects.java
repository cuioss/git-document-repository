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

import static java.nio.charset.StandardCharsets.US_ASCII;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;


import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;

/**
 * Objects a remote may send that JGit 7.8.1 reads with an unchecked exception (checked against the sources of
 * {@code org.eclipse.jgit} 7.8.1.202611041320-r): a tree that ends inside an entry, which
 * {@code CanonicalTreeParser.parseEntry} reads past its end ({@link ArrayIndexOutOfBoundsException}), and a committer
 * line whose seconds lie beyond {@link Instant#MAX}, which {@code RawParseUtils.parsePersonIdent} hands to
 * {@code Instant.ofEpochSecond} ({@link java.time.DateTimeException}).
 */
final class MalformedObjects {

    /** The shape of a tree that ends inside the object id of its one entry. */
    static final String ENDS_IN_ID = "tree that ends inside the object id of its entry";

    /** The shape of a tree that ends inside the name of its one entry. */
    static final String ENDS_IN_NAME = "tree that ends inside the name of its entry";

    /** Seconds since the epoch beyond {@code Instant.MAX} (31556889864403199), within the range of a {@code long}. */
    static final String OUT_OF_RANGE_SECONDS = "99999999999999999";

    /** The committer time a raw commit of {@link #withCommitterOutOfRange} is built with before it is replaced. */
    private static final Instant BUILT_AT = Instant.ofEpochSecond(1_234_567_890);

    private MalformedObjects() {
    }

    /**
     * The raw bytes of a tree with one regular file of the given name, cut off in the given shape.
     *
     * @param name  the name of the entry
     * @param shape {@link #ENDS_IN_ID} or {@link #ENDS_IN_NAME}
     * @return the truncated tree
     */
    private static byte[] truncatedTree(String name, String shape) {
        String entry = "100644 " + name;
        if (ENDS_IN_NAME.equals(shape)) {
            return entry.getBytes(US_ASCII);
        }
        byte[] named = (entry + "\0").getBytes(US_ASCII);
        return Arrays.copyOf(named, named.length + Constants.OBJECT_ID_LENGTH / 2);
    }

    /**
     * Writes a commit onto a reference, forcing it, whose tree holds one regular file named by an object id, as a notes
     * tree holds a note, truncated; the reference update parses the commit, not its tree, and no inserter checks a
     * tree.
     *
     * @param repository the repository
     * @param ref        the reference, for example a notes reference
     * @param annotated  the object id the entry of the tree is named by
     * @param shape      {@link #ENDS_IN_ID} or {@link #ENDS_IN_NAME}
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId truncatedTreeCommit(Repository repository, String ref, ObjectId annotated, String shape)
            throws IOException {
        return truncatedTreeCommit(repository, ref, truncatedTree(annotated.name(), shape), "m");
    }

    /**
     * Writes a commit whose tree holds one regular file of the given name, truncated, onto a reference, forcing it.
     *
     * @param repository the repository
     * @param ref        the reference, for example a checkpoint tag or a branch
     * @param name       the name of the entry, for example {@code refs} or the directory of a collection
     * @param message    the message of the commit
     * @param shape      {@link #ENDS_IN_ID} or {@link #ENDS_IN_NAME}
     * @param parents    the parents of the commit
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId truncatedTreeCommit(Repository repository, String ref, String name, String message, String shape,
            ObjectId... parents) throws IOException {
        return truncatedTreeCommit(repository, ref, truncatedTree(name, shape), message, parents);
    }

    /**
     * Writes a commit whose tree holds one directory with a truncated tree onto a reference, forcing it: the root tree
     * is whole, the tree of the directory ends inside its one entry.
     *
     * @param repository the repository
     * @param ref        the reference, for example a branch
     * @param directory  the name of the directory
     * @param name       the name of the entry of the truncated tree
     * @param shape      {@link #ENDS_IN_ID} or {@link #ENDS_IN_NAME}
     * @param parents    the parents of the commit
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId truncatedDirectoryCommit(Repository repository, String ref, String directory, String name,
            String shape, ObjectId... parents) throws IOException {
        var root = new TreeFormatter();
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            root.append(directory, FileMode.TREE, inserter.insert(Constants.OBJ_TREE, truncatedTree(name, shape)));
            inserter.flush();
        }
        return truncatedTreeCommit(repository, ref, root.toByteArray(), "m", parents);
    }

    private static ObjectId truncatedTreeCommit(Repository repository, String ref, byte[] tree, String message,
            ObjectId... parents) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var commit = new CommitBuilder();
            var ident = new PersonIdent("a", "", BUILT_AT, ZoneOffset.UTC);
            commit.setTreeId(inserter.insert(Constants.OBJ_TREE, tree));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(message);
            var id = inserter.insert(commit);
            inserter.flush();
            setRef(repository, ref, id);
            return id;
        }
    }

    /**
     * Writes a commit whose tree line is no object id, which JGit 7.8.1 {@code RevCommit.parseCanonical} reads with
     * {@code InvalidObjectIdException}; no reference points at it, since a reference update parses its new target.
     *
     * @param repository the repository
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId invalidTreeIdCommit(Repository repository) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var id = inserter.insert(Constants.OBJ_COMMIT,
                    ("tree " + "z".repeat(Constants.OBJECT_ID_STRING_LENGTH) + "\n\n").getBytes(US_ASCII));
            inserter.flush();
            return id;
        }
    }

    /**
     * Points a reference of a repository on disk at an object by writing its loose reference file, without the parse
     * of the new target that a {@code RefUpdate} of JGit 7.8.1 makes ({@code RefUpdate.safeParseNew}), so a reference
     * can name a commit such as {@link #invalidTreeIdCommit} that JGit cannot parse. A loose reference takes precedence
     * over a packed one of the same name.
     *
     * @param repository the repository, stored in its git directory
     * @param ref        the full name of the reference
     * @param id         the object the reference names
     * @throws IOException if the reference file cannot be written
     */
    static void writeLooseRef(Repository repository, String ref, ObjectId id) throws IOException {
        Path file = repository.getDirectory().toPath().resolve(ref);
        Files.createDirectories(file.getParent());
        Files.writeString(file, id.name() + "\n", US_ASCII);
    }

    /**
     * Records an object as the fetched tip of a branch of a writer's clone ({@link StoreReferences#FETCHED_HEADS}), by
     * {@link #writeLooseRef}: every fetch and open of the writer moves the branch to its fetched tip
     * ({@code BranchHold}), so a tip a test writes into the branch itself stays only when the fetched reference names
     * it too.
     *
     * @param repository the clone, stored in its git directory
     * @param branch     the full name of the branch
     * @param id         the object the fetched reference names
     * @throws IOException if the reference file cannot be written
     */
    static void writeFetchedTip(Repository repository, String branch, ObjectId id) throws IOException {
        writeLooseRef(repository, StoreReferences.FETCHED_HEADS + branch.substring(StoreReferences.HEADS.length()),
                id);
    }

    /**
     * Builds a commit with {@link #BUILT_AT} as its time and replaces the seconds of its committer line by
     * {@link #OUT_OF_RANGE_SECONDS}.
     *
     * @param commit the commit, author and committer set to {@link #committedAt}
     * @return the raw commit with the committer time out of range
     * @throws IOException as {@code CommitBuilder.build}, for an encoding it does not know
     */
    static byte[] withCommitterOutOfRange(CommitBuilder commit) throws IOException {
        String raw = new String(commit.build(), UTF_8);
        String committed = " " + BUILT_AT.getEpochSecond() + " +0000\n\n";
        assertTrue(raw.contains(committed), "the committer line ends the header");
        return raw.replace(committed, " " + OUT_OF_RANGE_SECONDS + " +0000\n\n").getBytes(UTF_8);
    }

    /**
     * The identity whose time {@link #withCommitterOutOfRange} replaces.
     *
     * @param name the name
     * @return the identity at {@link #BUILT_AT}
     */
    static PersonIdent committedAt(String name) {
        return new PersonIdent(name, "", BUILT_AT, ZoneOffset.UTC);
    }

    /**
     * Writes a commit whose committer time lies beyond {@link Instant#MAX} onto a reference, forcing it; the reference
     * update parses the commit, whose time JGit's commit parse reads as an {@code int} without an exception.
     *
     * @param repository the repository
     * @param ref        the reference
     * @param tree       the tree of the commit
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId committerOutOfRangeCommit(Repository repository, String ref, ObjectId tree) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var commit = new CommitBuilder();
            commit.setTreeId(tree);
            commit.setAuthor(committedAt("a"));
            commit.setCommitter(committedAt("a"));
            commit.setMessage("m");
            var id = inserter.insert(Constants.OBJ_COMMIT, withCommitterOutOfRange(commit));
            inserter.flush();
            setRef(repository, ref, id);
            return id;
        }
    }

    private static void setRef(Repository repository, String ref, ObjectId id) throws IOException {
        RefUpdate update = repository.updateRef(ref);
        update.setNewObjectId(id);
        update.setForceUpdate(true);
        var result = update.update();
        assertTrue(result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED
                || result == RefUpdate.Result.FAST_FORWARD, () -> "the fixture reference is written: " + result);
    }
}
