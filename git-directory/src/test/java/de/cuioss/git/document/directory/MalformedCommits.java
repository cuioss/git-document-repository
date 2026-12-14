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
package de.cuioss.git.document.directory;

import static java.nio.charset.StandardCharsets.US_ASCII;

import java.io.IOException;
import java.nio.file.Files;


import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;

/**
 * Commits a remote may send that JGit 7.8.1 reads with an unchecked exception (checked against the sources of
 * {@code org.eclipse.jgit} 7.8.1.202611041320-r): a commit whose tree line is no object id, which
 * {@code RevCommit.parseCanonical} reads with {@link org.eclipse.jgit.errors.InvalidObjectIdException}; a commit that
 * ends after its tree line, which it reads past its end with {@link ArrayIndexOutOfBoundsException} while looking for a
 * parent line; a commit whose parent line names its own tree, which {@code RevWalk.lookupCommit} casts unchecked
 * ({@link ClassCastException}); and a commit whose tree holds a directory that ends inside the name of its one entry,
 * which {@code CanonicalTreeParser} reads past its end ({@link ArrayIndexOutOfBoundsException}). A copy of the shapes
 * of {@code MalformedObjects} of {@code git-store} the readers of this module need.
 */
final class MalformedCommits {

    private MalformedCommits() {
    }

    /**
     * Writes a commit whose tree line is no object id.
     *
     * @param repository the repository
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId invalidTreeIdCommit(Repository repository) throws IOException {
        return insert(repository, ("tree " + "z".repeat(Constants.OBJECT_ID_STRING_LENGTH) + "\n\n").getBytes(US_ASCII));
    }

    /**
     * Writes a commit that ends right after its tree line, naming the empty tree.
     *
     * @param repository the repository
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId endsAfterTreeLineCommit(Repository repository) throws IOException {
        return insert(repository, ("tree " + emptyTree(repository).name() + "\n").getBytes(US_ASCII));
    }

    /**
     * Writes a commit whose one parent line names its own tree, so a walk that parsed the commit holds that id as a
     * tree when it looks the parent up as a commit.
     *
     * @param repository the repository
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId parentIsItsTreeCommit(Repository repository) throws IOException {
        ObjectId tree = emptyTree(repository);
        return insert(repository, ("tree " + tree.name() + "\nparent " + tree.name()
                + "\nauthor a <> 1234567890 +0000\ncommitter a <> 1234567890 +0000\n\nm\n").getBytes(US_ASCII));
    }

    /**
     * Writes a valid commit on the parents, holding the empty tree.
     *
     * @param repository the repository
     * @param parents    the parents, which may be malformed commits
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId childOf(Repository repository, ObjectId... parents) throws IOException {
        return commit(repository, emptyTree(repository), parents);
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
        var root = new TreeFormatter();
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            root.append(directory, FileMode.TREE,
                    inserter.insert(Constants.OBJ_TREE, ("100644 " + name).getBytes(US_ASCII)));
            inserter.flush();
        }
        ObjectId tree;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            tree = inserter.insert(root);
            inserter.flush();
        }
        return commit(repository, tree);
    }

    /**
     * Points {@code main} of a repository on disk at an object by writing its loose reference file, since a reference
     * update of JGit 7.8.1 parses its new target and refuses a commit it cannot parse.
     *
     * @param repository the repository on disk
     * @param id         the object
     * @throws IOException if the file cannot be written
     */
    static void pointMainAt(Repository repository, ObjectId id) throws IOException {
        Files.writeString(repository.getDirectory().toPath().resolve(MainTip.MAIN), id.name() + "\n", US_ASCII);
    }

    private static ObjectId emptyTree(Repository repository) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var id = inserter.insert(new TreeFormatter());
            inserter.flush();
            return id;
        }
    }

    private static ObjectId commit(Repository repository, ObjectId tree, ObjectId... parents) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var commit = new CommitBuilder();
            var ident = new PersonIdent("a", "");
            commit.setTreeId(tree);
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage("m");
            var id = inserter.insert(commit);
            inserter.flush();
            return id;
        }
    }

    private static ObjectId insert(Repository repository, byte[] raw) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var id = inserter.insert(Constants.OBJ_COMMIT, raw);
            inserter.flush();
            return id;
        }
    }
}
