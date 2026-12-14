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
package de.cuioss.git.document.core;

import static java.nio.charset.StandardCharsets.US_ASCII;

import java.io.IOException;


import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;

/**
 * Commits a remote may send that JGit 7.8.1 reads with an unchecked exception or an absent value (checked against the
 * sources of {@code org.eclipse.jgit} 7.8.1.202611041320-r): a commit whose tree line is no object id, which
 * {@code RevCommit.parseCanonical} reads with {@link org.eclipse.jgit.errors.InvalidObjectIdException}; a commit whose
 * tree holds a directory that ends inside the name of its one entry, which {@code CanonicalTreeParser} reads past its
 * end with {@link ArrayIndexOutOfBoundsException}; a commit whose parent line names its own tree, which
 * {@code RevWalk.lookupCommit} casts unchecked ({@link ClassCastException}); a commit without an author or a committer
 * line, whose {@code getAuthorIdent} or {@code getCommitterIdent} returns {@code null}; and a commit whose committer
 * seconds lie beyond {@code Instant.MAX}, which {@code RawParseUtils.parsePersonIdent} hands to
 * {@code Instant.ofEpochSecond} ({@link java.time.DateTimeException}). A copy of the shapes of {@code MalformedObjects}
 * of {@code git-store} and {@code MalformedCommits} of {@code git-directory} the reader of this module needs; no object
 * is moved onto a reference.
 */
final class MalformedCommits {

    /** A well-formed author line. */
    private static final String AUTHOR = "author a <> 1234567890 +0000\n";

    /** A well-formed committer line. */
    private static final String COMMITTER = "committer a <> 1234567890 +0000\n";

    private MalformedCommits() {
    }

    /**
     * Writes a commit whose tree line is no object id; no reference can point at it, since a reference update parses
     * its new target.
     *
     * @param repository the repository
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId invalidTreeIdCommit(Repository repository) throws IOException {
        return raw(repository, "tree " + "z".repeat(Constants.OBJECT_ID_STRING_LENGTH) + "\n\n");
    }

    /**
     * Writes a commit whose root tree is whole and holds one directory whose tree ends inside the name of its one
     * entry; a reference may point at it, since a reference update parses the commit and not its tree.
     *
     * @param repository the repository
     * @param directory  the name of the directory
     * @param name       the name of the entry of the truncated tree
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId truncatedDirectoryCommit(Repository repository, String directory, String name)
            throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var root = new TreeFormatter();
            root.append(directory, FileMode.TREE,
                    inserter.insert(Constants.OBJ_TREE, ("100644 " + name).getBytes(US_ASCII)));
            var commit = new CommitBuilder();
            var ident = new PersonIdent("a", "");
            commit.setTreeId(inserter.insert(root));
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage("m");
            var id = inserter.insert(commit);
            inserter.flush();
            return id;
        }
    }

    /**
     * Writes a commit whose one parent line names its own tree, so a walk that parsed the commit holds that id as a
     * tree when it looks the parent up as a commit.
     *
     * @param repository the repository
     * @param tree       the tree of the commit, which must exist
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId parentIsItsTreeCommit(Repository repository, ObjectId tree) throws IOException {
        return raw(repository, "tree " + tree.name() + "\nparent " + tree.name() + "\n" + AUTHOR + COMMITTER + "\nm\n");
    }

    /**
     * Writes a commit without an author line, which the commit parse reads without an exception.
     *
     * @param repository the repository
     * @param tree       the tree of the commit
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId withoutAuthorCommit(Repository repository, ObjectId tree) throws IOException {
        return raw(repository, "tree " + tree.name() + "\n" + COMMITTER + "\nm\n");
    }

    /**
     * Writes a commit without a committer line, which the commit parse reads without an exception, its commit time 0.
     *
     * @param repository the repository
     * @param tree       the tree of the commit
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId withoutCommitterCommit(Repository repository, ObjectId tree) throws IOException {
        return raw(repository, "tree " + tree.name() + "\n" + AUTHOR + "\nm\n");
    }

    /**
     * Writes a commit whose committer seconds lie beyond {@code Instant.MAX} (31556889864403199), within the range of
     * a {@code long}; the commit parse reads them as an {@code int} without an exception.
     *
     * @param repository the repository
     * @param tree       the tree of the commit
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId committerOutOfRangeCommit(Repository repository, ObjectId tree) throws IOException {
        return raw(repository, "tree " + tree.name() + "\n" + AUTHOR
                + "committer a <> 99999999999999999 +0000\n\nm\n");
    }

    private static ObjectId raw(Repository repository, String commit) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var id = inserter.insert(Constants.OBJ_COMMIT, commit.getBytes(US_ASCII));
            inserter.flush();
            return id;
        }
    }
}
