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
package de.cuioss.git.document.testing;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HexFormat;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;

/**
 * Writes the malformed commits and trees a remote may send into a repository, for the tests of every module: the one
 * set of such shapes. Each factory inserts its objects through an {@link ObjectInserter} of the given repository, moves
 * no reference and returns the id of the object it wrote.
 * <p>
 * The exception each shape raises is named on its factory and was checked against JGit 8.0.0.202612020050-r;
 * {@code MalformedObjectsTest} asserts each of them on a raw JGit read, so a shape that a later JGit reads without the
 * named failure turns that test red.
 * <ul>
 * <li>A commit whose tree or parent line is no object id: {@code RevWalk.parseCommit} fails with
 * {@link org.eclipse.jgit.errors.InvalidObjectIdException} ({@link #invalidTreeIdCommit},
 * {@link #invalidParentIdCommit}).</li>
 * <li>A commit that ends within its header lines: {@code RevWalk.parseCommit} reads past its end with
 * {@link ArrayIndexOutOfBoundsException} ({@link #endsAfterTreeLineCommit}).</li>
 * <li>A commit whose parent line names its own tree, or whose tree line names a blob: {@code RevWalk.parseCommit} casts
 * the tree to a commit with {@link ClassCastException} ({@link #parentIsItsTreeCommit}), a read of the blob as a tree
 * fails with {@link org.eclipse.jgit.errors.IncorrectObjectTypeException} ({@link #treeIsBlobCommit}).</li>
 * <li>A tree that ends inside an entry: a {@code TreeWalk} over it reads past its end with
 * {@link ArrayIndexOutOfBoundsException} ({@link #truncatedTree}, {@link #truncatedDirectoryTree}).</li>
 * <li>A tree that contains itself many times: each object is well formed and small, and a recursive walk yields every
 * occurrence of every entry ({@link #repeatingTree}); in the form of a notes tree, {@link #fanOutTree} over
 * {@link #noteLeafTree}.</li>
 * <li>A tree entry whose raw mode is no canonical mode, such as {@code 100666}: a {@code TreeWalk} reads it, and
 * {@code getRawMode} keeps the raw mode while {@code getFileMode} canonicalises it ({@link #rawModeTree}).</li>
 * <li>A tree that holds one name twice: a {@code TreeWalk} reads both entries, and {@code DirCache.read} of the tree
 * fails with {@link IllegalStateException} for two files ({@link #twoFilesOfOneNameTree}) and with its subclass
 * {@link org.eclipse.jgit.errors.DirCacheNameConflictException} for a file and a directory
 * ({@link #fileAndDirectoryOfOneNameTree}); the message of either holds the name.</li>
 * <li>A commit without an author or committer line, or with a committer line that is no identity: the commit parses,
 * and {@code RevCommit.getAuthorIdent} or {@code getCommitterIdent} returns {@code null} ({@link #withoutAuthorCommit},
 * {@link #withoutCommitterCommit}, {@link #malformedCommitterCommit}).</li>
 * <li>A commit whose committer seconds lie beyond {@link Instant#MAX}: the commit parses, and
 * {@code RevCommit.getCommitterIdent} fails with {@link java.time.DateTimeException}
 * ({@link #committerOutOfRangeCommit}, {@link #withCommitterOutOfRange}).</li>
 * <li>A commit above {@link #WALK_LOAD_LIMIT} and the stream threshold of the reader that reads it:
 * {@code RevWalk.parseCommit} fails with {@link org.eclipse.jgit.errors.LargeObjectException}
 * ({@link #largeCommit}).</li>
 * </ul>
 * A commit whose tree line is no object id cannot be named by a reference written through a {@code RefUpdate}, which
 * parses its new target; {@link #writeLooseRef} names it in a repository on disk.
 *
 * @since 0.1
 */
public final class MalformedObjects {

    /**
     * Seconds since the epoch beyond {@code Instant.MAX} (31556889864403199), within the range of a {@code long}.
     */
    public static final String OUT_OF_RANGE_SECONDS = "99999999999999999";

    /**
     * The size up to which JGit 8.0.0 {@code RevWalk} loads a streamed object whole, 5 MiB; {@link #largeCommit} fails
     * a walk only above it.
     */
    public static final int WALK_LOAD_LIMIT = 5 * 1024 * 1024;

    /** The time of every identity the factories write, and the one {@link #withCommitterOutOfRange} replaces. */
    private static final Instant BUILT_AT = Instant.ofEpochSecond(1_234_567_890);

    /** The start of the tree line of a commit object, before the object id of its tree. */
    private static final String TREE_HEADER = "tree ";

    /** A well-formed author line at {@link #BUILT_AT}. */
    private static final String AUTHOR = "author a <> " + BUILT_AT.getEpochSecond() + " +0000\n";

    /** A well-formed committer line at {@link #BUILT_AT}. */
    private static final String COMMITTER = "committer a <> " + BUILT_AT.getEpochSecond() + " +0000\n";

    /** Where a truncated tree ends inside its one entry. */
    public enum TreeCut {

        /** The tree ends inside the name of its entry, before the terminating NUL. */
        IN_NAME,

        /** The tree ends inside the object id of its entry, after half of its bytes. */
        IN_ID
    }

    private MalformedObjects() {
        // static factories only
    }

    /**
     * Writes a commit whose tree line is no object id.
     *
     * @param repository the repository
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId invalidTreeIdCommit(Repository repository) throws IOException {
        return rawCommit(repository, TREE_HEADER + "z".repeat(Constants.OBJECT_ID_STRING_LENGTH) + "\n\n");
    }

    /**
     * Writes a commit whose one parent line is no object id.
     *
     * @param repository the repository
     * @param tree       the tree of the commit
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId invalidParentIdCommit(Repository repository, ObjectId tree) throws IOException {
        return rawCommit(repository, TREE_HEADER + tree.name() + "\nparent " + "z".repeat(Constants.OBJECT_ID_STRING_LENGTH)
                + "\n" + AUTHOR + COMMITTER + "\nm\n");
    }

    /**
     * Writes a commit with the line {@code pfoo bar} right after its tree line: JGit 8.0.0 reads every line there
     * that starts with {@code p} as a parent line and raises an {@code InvalidObjectIdException} for one without an
     * object id, where stock Git reads an unknown header. A fetch that brings the commit as the tip of a reference
     * fails when it parses that tip.
     *
     * @param repository the repository
     * @param tree       the tree of the commit
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId parentLikeLineCommit(Repository repository, ObjectId tree) throws IOException {
        return rawCommit(repository, TREE_HEADER + tree.name() + "\npfoo bar\n" + AUTHOR + COMMITTER + "\nm\n");
    }

    /**
     * Writes a commit that ends right after its tree line, which JGit reads on while it looks for a parent line.
     *
     * @param repository the repository
     * @param tree       the tree of the commit
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId endsAfterTreeLineCommit(Repository repository, ObjectId tree) throws IOException {
        return rawCommit(repository, TREE_HEADER + tree.name() + "\n");
    }

    /**
     * Writes a commit whose one parent line names its own tree, so a walk that parsed the commit holds that id as a
     * tree when it looks the parent up as a commit ({@code RevWalk.lookupCommit}).
     *
     * @param repository the repository
     * @param tree       the tree of the commit, also named as its parent
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId parentIsItsTreeCommit(Repository repository, ObjectId tree) throws IOException {
        return rawCommit(repository, TREE_HEADER + tree.name() + "\nparent " + tree.name() + "\n" + AUTHOR + COMMITTER
                + "\nm\n");
    }

    /**
     * Writes a blob and a commit whose tree line names it. The commit parses; a read of its tree as a tree, by a
     * {@code TreeWalk} or {@code ObjectReader.open(id, Constants.OBJ_TREE)}, fails.
     *
     * @param repository the repository
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId treeIsBlobCommit(Repository repository) throws IOException {
        ObjectId blob;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            blob = inserter.insert(Constants.OBJ_BLOB, "m\n".getBytes(US_ASCII));
            inserter.flush();
        }
        return rawCommit(repository, TREE_HEADER + blob.name() + "\n" + AUTHOR + COMMITTER + "\nm\n");
    }

    /**
     * Writes a tree with one regular file of the given name, cut off inside that entry. No inserter checks a tree, and
     * a reference update parses a commit, not its tree, so a commit on it can be named by a reference.
     *
     * @param repository the repository
     * @param name       the name of the entry, for example the object id a notes tree names a note by
     * @param cut        where the tree ends
     * @return the id of the tree
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId truncatedTree(Repository repository, String name, TreeCut cut) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var id = inserter.insert(Constants.OBJ_TREE, truncatedTreeBytes(name, cut));
            inserter.flush();
            return id;
        }
    }

    /**
     * Writes a whole root tree holding one directory whose tree is cut off inside its one entry.
     *
     * @param repository the repository
     * @param directory  the name of the directory
     * @param name       the name of the entry of the truncated tree
     * @param cut        where the tree of the directory ends
     * @return the id of the root tree
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId truncatedDirectoryTree(Repository repository, String directory, String name, TreeCut cut)
            throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var root = new TreeFormatter();
            root.append(directory, FileMode.TREE, inserter.insert(Constants.OBJ_TREE, truncatedTreeBytes(name, cut)));
            var id = inserter.insert(root);
            inserter.flush();
            return id;
        }
    }

    /**
     * Writes a tree of directories named as the fan-out directories of a notes tree are, by two hex digits from
     * {@code 00} on, each naming the same tree. Stacked, and over a {@link #noteLeafTree}, a few such trees stand for a
     * notes tree of any size: every path through them is the path of another note.
     *
     * @param repository the repository
     * @param names      the number of directories, 1 to 256
     * @param below      the tree every directory names
     * @return the id of the tree
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId fanOutTree(Repository repository, int names, ObjectId below) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            for (int name = 0; name < names; name++) {
                tree.append(HexFormat.of().toHexDigits((byte) name), FileMode.TREE, below);
            }
            ObjectId id = inserter.insert(tree);
            inserter.flush();
            return id;
        }
    }

    /**
     * Writes a tree of files named as the notes of a notes tree are below its fan-out directories: by the rest of an
     * object id, here the hex numbers from 0 on with {@code digits} digits, each naming one blob, whose content is
     * base64 ({@code YQ==}).
     *
     * @param repository the repository
     * @param names      the number of files, at least 1
     * @param digits     the hex digits of a name: 40 less two for each fan-out directory above the tree; with
     *                   fewer than twelve, the ids of the notes all have the hash JGit 8.0.0 gives an object id
     * @return the id of the tree
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId noteLeafTree(Repository repository, int names, int digits) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            ObjectId note = inserter.insert(Constants.OBJ_BLOB, "YQ==".getBytes(US_ASCII));
            var tree = new TreeFormatter();
            for (int name = 0; name < names; name++) {
                tree.append(noteName(name, digits), FileMode.REGULAR_FILE, note);
            }
            ObjectId id = inserter.insert(tree);
            inserter.flush();
            return id;
        }
    }

    /**
     * The name of a file of {@link #noteLeafTree}: the number in hex, in the order of the numbers. A name of twelve
     * digits and more holds it in its fifth to twelfth digit, so that below two fan-out directories it lies in the
     * bytes JGit 8.0.0 {@code AnyObjectId.hashCode()} reads and the ids of a leaf differ in their hash; a shorter name
     * holds it at its end.
     */
    private static String noteName(int number, int digits) {
        String hex = Integer.toHexString(number);
        if (digits < 12) {
            return "0".repeat(digits - hex.length()) + hex;
        }
        return "0".repeat(12 - hex.length()) + hex + "0".repeat(digits - 12);
    }

    /**
     * Writes a tree that contains itself many times: {@code levels} trees, each naming the one below it {@code fanout}
     * times, under different names, the lowest one naming one blob {@code fanout} times. Every tree is well formed, and
     * the objects are few and small, but a walk over the root sees every occurrence:
     * {@code fanout + fanout^2 + ... + fanout^levels} entries, one million and more for ten names on six levels. With a
     * fanout of 1 it is a chain of directories with one file at the end.
     *
     * @param repository the repository
     * @param fanout     the number of names in each tree, 1 to 100
     * @param levels     the number of levels of the tree, at least 1; the files are on the last one
     * @return the id of the root tree
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId repeatingTree(Repository repository, int fanout, int levels) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            ObjectId below = inserter.insert(Constants.OBJ_BLOB, "a".getBytes(US_ASCII));
            FileMode mode = FileMode.REGULAR_FILE;
            for (int level = 0; level < levels; level++) {
                var tree = new TreeFormatter();
                for (int name = 0; name < fanout; name++) {
                    // two digits, so the names are in the order Git sorts a tree in
                    tree.append("r" + name / 10 + name % 10, mode, below);
                }
                below = inserter.insert(tree);
                mode = FileMode.TREE;
            }
            inserter.flush();
            return below;
        }
    }

    /**
     * Writes a tree with one entry of the given name whose mode is the given raw mode as written, such as
     * {@code 0100666}, a regular file with other permission bits than {@code 100644}. JGit 8.0.0 {@code TreeFormatter}
     * writes the canonical modes of {@link FileMode} only and {@code FileMode.fromBits} canonicalises, so the tree is
     * written byte for byte. A {@code TreeWalk} over it reads the entry without an exception: {@code getRawMode} returns
     * the raw mode, while {@code getFileMode} returns the canonical mode, {@link FileMode#REGULAR_FILE} for
     * {@code 0100666}.
     *
     * @param repository the repository
     * @param name       the name of the entry
     * @param rawMode    the raw mode of the entry, for example {@code 0100666}
     * @param id         the object the entry names
     * @return the id of the tree
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId rawModeTree(Repository repository, String name, int rawMode, ObjectId id)
            throws IOException {
        byte[] header = (Integer.toOctalString(rawMode) + " " + name + "\0").getBytes(UTF_8);
        byte[] entry = Arrays.copyOf(header, header.length + Constants.OBJECT_ID_LENGTH);
        id.copyRawTo(entry, header.length);
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = inserter.insert(Constants.OBJ_TREE, entry);
            inserter.flush();
            return tree;
        }
    }

    /**
     * Writes a tree with two files of the given name, each with content of its own. JGit 8.0.0 {@code TreeFormatter}
     * appends what it is given and compares no names, and {@code DirCache.read} of the tree fails with an
     * {@link IllegalStateException} whose message holds the name ({@code DirCacheBuilder.finish}: "Duplicate stages not
     * allowed").
     *
     * @param repository the repository
     * @param name       the name both entries carry
     * @return the id of the tree
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId twoFilesOfOneNameTree(Repository repository, String name) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(name, FileMode.REGULAR_FILE, inserter.insert(Constants.OBJ_BLOB, "a".getBytes(US_ASCII)));
            tree.append(name, FileMode.REGULAR_FILE, inserter.insert(Constants.OBJ_BLOB, "b".getBytes(US_ASCII)));
            ObjectId id = inserter.insert(tree);
            inserter.flush();
            return id;
        }
    }

    /**
     * Writes a tree with a file and a directory of the given name, the directory holding one file {@code below}, in
     * the order Git sorts a tree in: the file first. {@code DirCache.read} of the tree fails with a
     * {@link org.eclipse.jgit.errors.DirCacheNameConflictException}, a subclass of {@link IllegalStateException}, whose
     * message holds both paths (JGit 8.0.0 {@code DirCacheBuilder.finish}).
     *
     * @param repository the repository
     * @param name       the name both entries carry
     * @param below      the name of the file in the directory
     * @return the id of the tree
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId fileAndDirectoryOfOneNameTree(Repository repository, String name, String below)
            throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            ObjectId blob = inserter.insert(Constants.OBJ_BLOB, "a".getBytes(US_ASCII));
            var directory = new TreeFormatter();
            directory.append(below, FileMode.REGULAR_FILE, blob);
            var tree = new TreeFormatter();
            tree.append(name, FileMode.REGULAR_FILE, blob);
            tree.append(name, FileMode.TREE, inserter.insert(directory));
            ObjectId id = inserter.insert(tree);
            inserter.flush();
            return id;
        }
    }

    /**
     * Writes a commit without an author line, which the commit parse reads without an exception.
     *
     * @param repository the repository
     * @param tree       the tree of the commit
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId withoutAuthorCommit(Repository repository, ObjectId tree) throws IOException {
        return rawCommit(repository, TREE_HEADER + tree.name() + "\n" + COMMITTER + "\nm\n");
    }

    /**
     * Writes a commit without a committer line, which the commit parse reads without an exception, its commit time 0.
     *
     * @param repository the repository
     * @param tree       the tree of the commit
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId withoutCommitterCommit(Repository repository, ObjectId tree) throws IOException {
        return rawCommit(repository, TREE_HEADER + tree.name() + "\n" + AUTHOR + "\nm\n");
    }

    /**
     * Writes a commit whose committer line, the last line of its header, carries no e-mail address in angle brackets,
     * so it is no identity; the commit parse reads it without an exception, its commit time 0.
     * <p>
     * A malformed identity line is {@code null} only as the last line of the header: JGit 8.0.0
     * {@code RawParseUtils.parsePersonIdent} that finds no {@code <} up to the end of the line reads the e-mail address
     * from the start of the next line, and returns {@code null} only when that line is empty.
     *
     * @param repository the repository
     * @param tree       the tree of the commit
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId malformedCommitterCommit(Repository repository, ObjectId tree) throws IOException {
        return rawCommit(repository, TREE_HEADER + tree.name() + "\n" + AUTHOR + "committer a " + BUILT_AT.getEpochSecond()
                + " +0000\n\nm\n");
    }

    /**
     * Writes a commit whose committer seconds are {@link #OUT_OF_RANGE_SECONDS}; the commit parse reads its commit
     * time as an {@code int} without an exception.
     *
     * @param repository the repository
     * @param tree       the tree of the commit
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId committerOutOfRangeCommit(Repository repository, ObjectId tree) throws IOException {
        return rawCommit(repository, TREE_HEADER + tree.name() + "\n" + AUTHOR + "committer a <> " + OUT_OF_RANGE_SECONDS
                + " +0000\n\nm\n");
    }

    /**
     * The raw bytes of a commit whose committer seconds are replaced by {@link #OUT_OF_RANGE_SECONDS}, for a commit a
     * test builds itself, for example one it signs.
     *
     * @param commit the commit, its committer set to {@link #builtAt} and no line of its message ending in
     *               {@code " 1234567890 +0000"}
     * @return the raw commit with the committer time out of range
     * @throws IOException as {@code CommitBuilder.build}, for an encoding it does not know
     * @throws IllegalArgumentException if the committer line of the commit does not end its header at {@link #builtAt}
     */
    public static byte[] withCommitterOutOfRange(CommitBuilder commit) throws IOException {
        String raw = new String(commit.build(), UTF_8);
        String committed = " " + BUILT_AT.getEpochSecond() + " +0000\n\n";
        if (!raw.contains(committed)) {
            throw new IllegalArgumentException("The committer line does not end the header at the fixture time");
        }
        return raw.replace(committed, " " + OUT_OF_RANGE_SECONDS + " +0000\n\n").getBytes(UTF_8);
    }

    /**
     * An identity at the time every factory writes, the one {@link #withCommitterOutOfRange} replaces.
     *
     * @param name the name
     * @return the identity, without an e-mail address
     */
    public static PersonIdent builtAt(String name) {
        return new PersonIdent(name, "", BUILT_AT, ZoneOffset.UTC);
    }

    /**
     * Writes a commit whose message makes its raw form longer than the given number of bytes. A {@code RevWalk} fails
     * on it when its {@code ObjectReader} streams the commit ({@code ObjectReader.setStreamFileThreshold} at or below
     * its size, or the reader options of an in-memory object database) and the commit is above
     * {@link #WALK_LOAD_LIMIT}, up to which JGit 8.0.0 {@code RevWalk.getCachedBytes} loads a streamed object whole.
     *
     * @param repository the repository
     * @param tree       the tree of the commit
     * @param size       the number of bytes the commit exceeds, above {@link #WALK_LOAD_LIMIT} for the walk to fail
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId largeCommit(Repository repository, ObjectId tree, int size) throws IOException {
        return commit(repository, tree, "x".repeat(size));
    }

    /**
     * Writes a well-formed commit with the given tree, message and parents, at {@link #builtAt}; the tree and the
     * parents may be malformed objects of this class.
     *
     * @param repository the repository
     * @param tree       the tree of the commit
     * @param message    the message of the commit
     * @param parents    the parents of the commit
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId commit(Repository repository, ObjectId tree, String message, ObjectId... parents)
            throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var commit = new CommitBuilder();
            var ident = builtAt("a");
            commit.setTreeId(tree);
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
     * Writes the empty tree.
     *
     * @param repository the repository
     * @return the id of the empty tree
     * @throws IOException if the repository cannot be written
     */
    public static ObjectId emptyTree(Repository repository) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var id = inserter.insert(new TreeFormatter());
            inserter.flush();
            return id;
        }
    }

    /**
     * Points a reference of a repository on disk at an object by writing its loose reference file, without the parse
     * of the new target a {@code RefUpdate} of JGit 8.0.0 makes ({@code RefUpdate.safeParseNew}), so a reference can
     * name a commit JGit cannot parse. A loose reference takes precedence over a packed one of the same name.
     *
     * @param repository the repository, stored in its git directory
     * @param ref        the full name of the reference
     * @param id         the object the reference names
     * @throws IOException if the reference file cannot be written
     * @throws IllegalArgumentException if the repository has no git directory, as an in-memory one
     */
    public static void writeLooseRef(Repository repository, String ref, ObjectId id) throws IOException {
        var directory = repository.getDirectory();
        if (directory == null) {
            throw new IllegalArgumentException("The repository has no git directory");
        }
        Path file = directory.toPath().resolve(ref);
        Files.createDirectories(file.getParent());
        Files.writeString(file, id.name() + "\n", US_ASCII);
    }

    private static byte[] truncatedTreeBytes(String name, TreeCut cut) {
        String entry = "100644 " + name;
        if (cut == TreeCut.IN_NAME) {
            return entry.getBytes(US_ASCII);
        }
        byte[] named = (entry + "\0").getBytes(US_ASCII);
        return Arrays.copyOf(named, named.length + Constants.OBJECT_ID_LENGTH / 2);
    }

    private static ObjectId rawCommit(Repository repository, String commit) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var id = inserter.insert(Constants.OBJ_COMMIT, commit.getBytes(US_ASCII));
            inserter.flush();
            return id;
        }
    }
}
