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
package de.cuioss.git.document.core.worktrees;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.core.worktrees.WorktreeOperations.Worktree;
import lombok.experimental.UtilityClass;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.jspecify.annotations.Nullable;

/**
 * The linked-worktree administration files of git, read and written natively, since JGit has no
 * {@code git worktree} command. A linked worktree {@code <name>} consists of
 * {@code <common>/worktrees/<name>/} holding {@code gitdir} (the path of the worktree's {@code .git} file),
 * {@code commondir} ({@code ../..}), {@code HEAD}, its index, and an optional {@code locked} file, and of the
 * worktree's {@code .git} file pointing back with {@code gitdir: <admin dir>}. The layout is git's own, so
 * {@code git worktree list} reads it.
 * <p>
 * The code is taken from {@code pm-provider-git} and changed in five points. The administration directory is claimed
 * atomically: {@link #create(Path, Path, String)} creates it with {@link Files#createDirectory} and moves to the next
 * numeric suffix when the name is taken, so two concurrent creations on one repository never share an administration
 * directory. Every file is written to a partial file and moved into place, {@code HEAD} last, and a creation that
 * fails removes the administration directory it claimed. {@link #list(Path)} skips an entry whose {@code gitdir} or
 * {@code HEAD} is not (yet, or no longer) present, and resolves a relative {@code gitdir} against the administration
 * directory. {@link #reserveBranch(Path, String)} reserves a branch, a new one like an existing one, for one creation,
 * and {@link #releaseBranch(Path, String)} deletes a reservation an ended process left behind.
 * <p>
 * A reservation records the claim of its addition ({@link #recordClaim(Path, Claim)}), from which
 * {@link AbandonedAddition} removes what an addition left whose process ended. A working tree is prunable by the
 * attributes of its {@code .git} file ({@link #isPresent(Path, LinkOption...)}), and the branches a rebase or a bisect holds are read
 * from the state files of every working tree ({@link #operationBranches(Path)}). The {@code .git} file of a working
 * tree is written to a partial file beside it and moved over the claim of its addition; a process that ends between
 * the two leaves that partial file, which {@link #deletePartialGitFile(Path, List)} deletes.
 *
 * @since 0.1
 */
@UtilityClass
final class LinkedWorktrees {

    static final String WORKTREES = "worktrees";
    static final String LOCKED = "locked";

    /** The text of the lock an addition holds on its working tree until the checkout is complete. */
    static final String INITIALIZING = "initializing";

    /** The directory of an administration directory that holds the repositories of the submodules of its tree. */
    static final String MODULES = "modules";

    /** The file of an administration directory that holds the index of its working tree. */
    static final String INDEX = "index";

    /** The first line of a recorded claim whose target directory the addition created. */
    private static final String CREATED = "created";

    /** The first line of a recorded claim whose target directory the caller supplied. */
    private static final String SUPPLIED = "supplied";

    /** The size above which a reservation file holds no claim this class wrote, and a {@code .git} file no path. */
    private static final long MAX_CLAIM_BYTES = 16L * 1024;

    /** The character that starts an escape in a recorded path: itself, or {@code n} for a line break. */
    private static final char ESCAPE = '\\';

    /** The start of a {@code .git} file that names a git directory. */
    private static final String GITDIR_PREFIX = "gitdir: ";

    /** The file of a rebase that names the branch being rebased, in each of the two directories of a rebase. */
    private static final List<String> REBASE_HEAD_NAMES = List.of("rebase-merge/head-name", "rebase-apply/head-name");

    /** The file of a bisect that names what it started on. */
    private static final String BISECT_START = "BISECT_START";
    private static final String COMMONDIR = "commondir";
    private static final String REF_PREFIX = "ref: ";

    /** The suffix of a file while it is written, before it is moved into place. */
    private static final String PARTIAL_SUFFIX = ".partial";

    /** The prefix of the reservation file of a branch in the common directory. */
    private static final String RESERVATION_PREFIX = "worktree-branch-";

    /**
     * Writes the administration files of a new linked worktree, locked while initializing. {@code HEAD} is written
     * last, so {@link #list(Path)} lists the worktree only once its {@code gitdir} and {@code HEAD} are complete. A
     * failed write removes the claimed administration directory and leaves the worktree directory to the caller.
     *
     * @param commonDir the common git directory
     * @param worktree  the canonical worktree root (must exist)
     * @param head      the content of {@code HEAD}: a full ref name or a commit id
     * @return the administration directory
     * @throws IOException if a file cannot be written
     */
    static Path create(Path commonDir, Path worktree, String head) throws IOException {
        Path admin = claimAdminDir(commonDir.resolve(WORKTREES), worktree.getFileName().toString());
        try {
            write(admin.resolve(LOCKED), INITIALIZING);
            write(admin.resolve(Constants.GITDIR_FILE), worktree.resolve(Constants.DOT_GIT).toString());
            write(admin.resolve(COMMONDIR), "../..");
            write(admin.resolve(Constants.HEAD), head.startsWith(Constants.R_REFS) ? REF_PREFIX + head : head);
            write(worktree.resolve(Constants.DOT_GIT), gitFileContent(admin));
        } catch (IOException e) {
            try {
                deleteTree(admin);
            } catch (IOException cleanup) {
                e.addSuppressed(cleanup);
            }
            throw e;
        }
        return admin;
    }

    /**
     * Lists the linked worktrees of a common git directory, ordered by name. An administration directory without
     * {@code gitdir} or {@code HEAD} is being initialized or removed and is skipped; a locked worktree whose files are
     * complete is listed, locked.
     * <p>
     * An I/O error while the entries of {@code worktrees} are iterated surfaces from the iterator of the
     * {@link DirectoryStream} as the unchecked {@link DirectoryIteratorException} (JDK 25 {@code DirectoryStream}); it is
     * thrown here as the {@link IOException} it wraps, so every caller sees the failure as an I/O failure.
     *
     * @param commonDir the common git directory
     * @return the linked worktrees
     * @throws IOException if the administration directories cannot be listed, a present administration file cannot be
     *                     read, or the {@code .git} file of a working tree cannot be inspected ({@link #isPresent})
     */
    static List<Worktree> list(Path commonDir) throws IOException {
        var result = new ArrayList<Worktree>();
        for (Path admin : adminDirectories(commonDir)) {
            entry(admin).ifPresent(result::add);
        }
        return result;
    }

    private static Optional<Worktree> entry(Path admin) throws IOException {
        Path gitFile;
        String head;
        try {
            gitFile = admin.resolve(read(admin.resolve(Constants.GITDIR_FILE))).normalize();
            head = read(admin.resolve(Constants.HEAD));
        } catch (NoSuchFileException _) {
            return Optional.empty();
        }
        Optional<String> branch = head.startsWith(REF_PREFIX)
                ? Optional.of(shortBranch(head.substring(REF_PREFIX.length())))
                : Optional.empty();
        Optional<String> id = ObjectId.isId(head) ? Optional.of(head) : Optional.empty();
        return Optional.of(Worktree.builder()
                .path(gitFile.getParent())
                .name(admin.getFileName().toString())
                .branch(branch.orElse(null))
                .head(id.orElse(null))
                .main(false)
                .locked(Files.exists(admin.resolve(LOCKED)))
                .prunable(!isPresent(gitFile))
                .build());
    }

    /**
     * Whether a file or directory is there, read from its attributes with {@link Files#readAttributes}: only a missing
     * entry is absence, which is a {@link NoSuchFileException}, a {@link NotDirectoryException}, and the plain
     * {@link FileSystemException} of an entry that lies below a file ({@link #belowNonDirectory}). Every other failure,
     * a denied access among them, propagates as the {@link IOException} it is, where {@link Files#exists} answers
     * {@code false}. So a linked working tree the process may not enter is not listed as prunable: the listing fails.
     *
     * @param entry   the path of the entry
     * @param options {@link LinkOption#NOFOLLOW_LINKS} to ask for the entry itself, so that a symbolic link to a
     *                missing target is there; without it a symbolic link is followed
     * @return whether the entry is there
     * @throws IOException if the entry cannot be inspected
     */
    static boolean isPresent(Path entry, LinkOption... options) throws IOException {
        try {
            Files.readAttributes(entry, BasicFileAttributes.class, options);
            return true;
        } catch (NoSuchFileException | NotDirectoryException _) {
            return false;
        } catch (FileSystemException e) {
            if (e.getClass() != FileSystemException.class || !belowNonDirectory(entry)) {
                throw e;
            }
            return false;
        }
    }

    /** Whether an ancestor of the path exists and is no directory, the condition of {@code ENOTDIR}. */
    static boolean belowNonDirectory(Path path) {
        for (Path ancestor = path.getParent(); ancestor != null; ancestor = ancestor.getParent()) {
            if (Files.exists(ancestor) && !Files.isDirectory(ancestor)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The branches a rebase or a bisect holds, of the main working tree and of every linked one: {@code HEAD} names no
     * branch while a rebase is stopped, and names another one while a bisect runs, so the branch is in use although no
     * working tree is listed with it. Read from the files git writes:
     * <ul>
     * <li>{@code rebase-merge/head-name} and {@code rebase-apply/head-name} hold the full name of the branch. A rebase
     * that started without one holds no branch: git 2.56.1 was observed to write {@code detached HEAD} then, and JGit
     * 8.0.0 {@code RebaseCommand.getHeadName} writes the commit id;</li>
     * <li>{@code BISECT_START} holds the short name of the branch, or the commit id of a bisect that started without
     * one (observed with git 2.56.1). A branch may be named like a commit id, and git 2.56.1 was observed to write
     * that name as any other, so the file does not tell the two apart: the value is answered as it stands, and
     * only an addition of a branch of exactly that name is refused for it.</li>
     * </ul>
     * The files of a linked working tree lie in its administration directory.
     *
     * @param commonDir the common git directory
     * @return the short names of the branches in use, and the commit ids of the bisects that started without one
     * @throws IOException if the administration directories cannot be listed or a present file cannot be read
     */
    static Set<String> operationBranches(Path commonDir) throws IOException {
        var gitDirectories = new ArrayList<Path>();
        gitDirectories.add(commonDir);
        gitDirectories.addAll(adminDirectories(commonDir));
        var branches = new LinkedHashSet<String>();
        for (Path gitDirectory : gitDirectories) {
            for (String headName : REBASE_HEAD_NAMES) {
                readIfPresent(gitDirectory.resolve(headName)).filter(name -> name.startsWith(Constants.R_HEADS))
                        .ifPresent(name -> branches.add(shortBranch(name)));
            }
            readIfPresent(gitDirectory.resolve(BISECT_START))
                    .filter(start -> !start.isEmpty()
                            && (start.startsWith(Constants.R_HEADS) || !start.startsWith(Constants.R_REFS)))
                    .ifPresent(start -> branches.add(shortBranch(start)));
        }
        return branches;
    }

    /** The trimmed content of a file, or empty for a file that is not there or goes while it is read. */
    private static Optional<String> readIfPresent(Path file) throws IOException {
        if (!isPresent(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(read(file));
        } catch (NoSuchFileException _) {
            return Optional.empty();
        }
    }

    /**
     * The administration directories of a common git directory, ordered by name. Whether an entry is a directory is
     * read from its attributes, so an entry that cannot be inspected, as every entry of a directory the process may
     * list and not enter, fails the read, where {@link Files#isDirectory} answers {@code false} and would leave the
     * entry out.
     *
     * @throws IOException if the entries cannot be listed or one of them cannot be inspected
     */
    private static List<Path> adminDirectories(Path commonDir) throws IOException {
        Path base = commonDir.resolve(WORKTREES);
        var admins = new ArrayList<Path>();
        if (!isDirectory(base)) {
            return admins;
        }
        for (Path entry : entries(base)) {
            if (isDirectory(entry)) {
                admins.add(entry);
            }
        }
        admins.sort(null);
        return admins;
    }

    /** Whether an entry is a directory, a missing one being none; any other failure to inspect it propagates. */
    private static boolean isDirectory(Path entry) throws IOException {
        try {
            return isPresent(entry) && Files.readAttributes(entry, BasicFileAttributes.class).isDirectory();
        } catch (NoSuchFileException _) {
            return false;
        }
    }

    /**
     * The entries of a directory. An I/O error while they are iterated surfaces from the iterator of the
     * {@link DirectoryStream} as the unchecked {@link DirectoryIteratorException} (JDK 25 {@code DirectoryStream}) and
     * is thrown here as the {@link IOException} it wraps.
     *
     * @param directory the directory
     * @return its entries, in the order of the file system
     * @throws IOException if the directory cannot be listed
     */
    static List<Path> entries(Path directory) throws IOException {
        var held = new ArrayList<Path>();
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
            entries.forEach(held::add);
        } catch (DirectoryIteratorException e) {
            throw e.getCause();
        }
        return held;
    }

    /**
     * The git directory the {@code .git} entry of a working-tree root names: the entry itself when it is a directory,
     * and for a file the path after {@code gitdir: }, without the line ends at its end and resolved against the root
     * (the form of gitrepository-layout(5), which JGit 8.0.0 {@code BaseRepositoryBuilder.getSymRef} reads too).
     *
     * @param root the root of a working tree
     * @return the named directory, or empty for a root without the entry and for a file that names none: an empty one,
     *         as an addition claims its target with, one of another content, and one above 16 KiB
     * @throws IOException if the entry cannot be inspected or read
     */
    static Optional<Path> gitDirectoryOf(Path root) throws IOException {
        Path entry = root.resolve(Constants.DOT_GIT);
        if (!isPresent(entry)) {
            return Optional.empty();
        }
        try {
            var attributes = Files.readAttributes(entry, BasicFileAttributes.class);
            if (attributes.isDirectory()) {
                return Optional.of(entry);
            }
            if (!attributes.isRegularFile() || attributes.size() > MAX_CLAIM_BYTES) {
                return Optional.empty();
            }
            String content = new String(Files.readAllBytes(entry), StandardCharsets.UTF_8);
            if (!content.startsWith(GITDIR_PREFIX)) {
                return Optional.empty();
            }
            String named = content.substring(GITDIR_PREFIX.length());
            int end = named.length();
            while (end > 0 && (named.charAt(end - 1) == '\n' || named.charAt(end - 1) == '\r')) {
                end--;
            }
            return end == 0 ? Optional.empty() : Optional.of(root.resolve(named.substring(0, end)).normalize());
        } catch (NoSuchFileException | InvalidPathException _) {
            return Optional.empty();
        }
    }

    /**
     * Whether the {@code .git} entry of a working-tree root names a git directory: the common directory for the main
     * working tree, the administration directory for a linked one.
     *
     * @param root         the root of a working tree
     * @param gitDirectory the git directory
     * @return whether the entry names that directory ({@link Files#isSameFile})
     * @throws IOException if the entry or the directory it names cannot be inspected
     */
    static boolean namesGitDirectory(Path root, Path gitDirectory) throws IOException {
        Optional<Path> named = gitDirectoryOf(root);
        return named.isPresent() && isPresent(named.get()) && Files.isSameFile(named.get(), gitDirectory);
    }

    /** The content of the {@code .git} file of a working tree with the given administration directory, one line. */
    private static String gitFileContent(Path admin) {
        return GITDIR_PREFIX + admin;
    }

    /**
     * Deletes the partial file {@link #create(Path, Path, String)} left beside the {@code .git} file of a target: the
     * one of an addition whose process ended after it wrote that file and before it moved it over its claim. The file
     * is the one of such an addition when it holds the line that names one of the given administration directories,
     * or a start of that line, as a write that was cut off leaves it, an empty file among them. Every other entry of
     * that name was written by someone else and is kept: one that holds anything else, as the whole line of another
     * administration directory or the line with more after it, and one that is no regular file. A file above 16 KiB
     * holds more than the line and is not read.
     *
     * @param target the target directory of the addition, which holds its claim
     * @param admins the administration directories the addition left, at least one
     * @throws IOException if the file cannot be inspected, read or deleted
     */
    static void deletePartialGitFile(Path target, List<Path> admins) throws IOException {
        Path partial = partialOf(target.resolve(Constants.DOT_GIT));
        try {
            var attributes = Files.readAttributes(partial, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!attributes.isRegularFile() || attributes.size() > MAX_CLAIM_BYTES) {
                return;
            }
            byte[] held = Files.readAllBytes(partial);
            if (admins.stream().anyMatch(admin -> startsLine(held, gitFileContent(admin) + "\n"))) {
                Files.delete(partial);
            }
        } catch (NoSuchFileException _) {
            // no partial file: the addition ended before it wrote one, or after it moved it into place
        }
    }

    /** Whether the bytes are the line, or the start of it a write that was cut off leaves. */
    private static boolean startsLine(byte[] held, String line) {
        byte[] whole = line.getBytes(StandardCharsets.UTF_8);
        return held.length <= whole.length && Arrays.equals(held, 0, held.length, whole, 0, held.length);
    }

    /**
     * A listed worktree without its branch and its {@code HEAD}: in a repository of the {@code reftable} format the
     * file {@code HEAD} of an administration directory is a stub, and the {@code HEAD} of the worktree is in a table
     * this class does not read.
     */
    static Worktree withoutHead(Worktree listed) {
        return Worktree.builder()
                .path(listed.path())
                .name(listed.name())
                .branch(null)
                .head(null)
                .main(false)
                .locked(listed.locked())
                .prunable(listed.prunable())
                .build();
    }

    /** Deletes a worktree directory (never following symbolic links) and its administration directory. */
    static void delete(Path commonDir, String name, Path worktree) throws IOException {
        deleteTree(worktree);
        deleteAdmin(commonDir, name);
    }

    /** Deletes the administration directory of a worktree and nothing else. */
    static void deleteAdmin(Path commonDir, String name) throws IOException {
        deleteTree(commonDir.resolve(WORKTREES).resolve(name));
    }

    /** Removes the initialization lock of the administration directory {@code admin}. */
    static void unlock(Path admin) throws IOException {
        Files.deleteIfExists(admin.resolve(LOCKED));
    }

    /**
     * Reserves a branch for one worktree creation: the reservation file of the branch in the common directory,
     * {@code worktree-branch-<SHA-1 of the full branch name>.lock}, is created with {@link Files#createFile}, which
     * fails when it exists, so of two concurrent reservations exactly one succeeds. The holder releases it with
     * {@link #release(Path)} once the worktree is checked out and unlocked, or once the rollback of a failed creation
     * has deleted the branch it created.
     * A reservation left by an ended process stays until {@link #releaseBranch(Path, String)} deletes it, which
     * {@link WorktreeOperations#releaseBranchReservation(Path, String)} offers to the caller.
     *
     * @param commonDir the common git directory
     * @param branchRef the full name of the branch
     * @return the reservation, or empty if the branch is reserved by another creation
     * @throws IOException if the reservation file cannot be created
     */
    static Optional<Path> reserveBranch(Path commonDir, String branchRef) throws IOException {
        try {
            return Optional.of(Files.createFile(reservationFile(commonDir, branchRef)));
        } catch (FileAlreadyExistsException _) {
            return Optional.empty();
        }
    }

    /** Releases a branch reservation returned by {@link #reserveBranch(Path, String)}. */
    static void release(Path reservation) throws IOException {
        Files.deleteIfExists(partialOf(reservation));
        Files.deleteIfExists(reservation);
    }

    /**
     * What an addition claimed before it reserved its branch, as its reservation file records it.
     *
     * @param root             the real root of the main working tree the addition was made at
     * @param target           the canonical target directory the addition claimed
     * @param createdDirectory whether the addition created that directory
     */
    record Claim(Path root, Path target, boolean createdDirectory) {
    }

    /**
     * Records the claim of an addition in its reservation file, so that
     * {@link AbandonedAddition#release} finds what the addition left when its process ended: three
     * lines, {@code created} or {@code supplied}, the root of the main working tree and the target directory. In a
     * path a backslash is written twice and a line break as a backslash and {@code n}, so every path keeps its line.
     * The file is written to a partial file and moved into place, so it is empty or holds the whole record, never a
     * part of it.
     *
     * @param reservation the reservation {@link #reserveBranch(Path, String)} returned
     * @param claim       the claim of the addition that holds the reservation
     * @throws IOException if the record cannot be written
     */
    static void recordClaim(Path reservation, Claim claim) throws IOException {
        write(reservation, (claim.createdDirectory() ? CREATED : SUPPLIED) + "\n" + escaped(claim.root()) + "\n"
                + escaped(claim.target()));
    }

    private static String escaped(Path path) {
        return path.toString().replace("\\", "\\\\").replace("\n", "\\n");
    }

    /**
     * Reads the claim a reservation file records. A file that holds anything else than a whole record of
     * {@link #recordClaim(Path, Claim)} records no claim: an empty one, as {@link #reserveBranch(Path, String)} creates
     * it and as an addition leaves it whose process ended before the record was written, one without the line end
     * after the target, one with a path that is no absolute, normalized path of this file system or holds another
     * escape than the two of a record, and one above 16 KiB. The content is decoded leniently, so no content makes the
     * read fail.
     *
     * @param reservation the reservation file
     * @return the recorded claim, or empty if the file records none
     * @throws NoSuchFileException if the branch has no reservation
     * @throws IOException         if the reservation file cannot be read
     */
    static Optional<Claim> readClaim(Path reservation) throws IOException {
        if (Files.size(reservation) > MAX_CLAIM_BYTES) {
            return Optional.empty();
        }
        String[] lines = new String(Files.readAllBytes(reservation), StandardCharsets.UTF_8).split("\n", -1);
        if (lines.length != 4 || !lines[3].isEmpty() || !CREATED.equals(lines[0]) && !SUPPLIED.equals(lines[0])) {
            return Optional.empty();
        }
        Optional<Path> root = recordedPath(lines[1]);
        Optional<Path> target = recordedPath(lines[2]);
        return root.isPresent() && target.isPresent()
                ? Optional.of(new Claim(root.get(), target.get(), CREATED.equals(lines[0])))
                : Optional.empty();
    }

    /** The path a line of a record holds, or empty for a line {@link #escaped(Path)} did not write. */
    private static Optional<Path> recordedPath(String line) {
        try {
            return unescaped(line).map(Path::of).filter(path -> path.isAbsolute() && path.equals(path.normalize()));
        } catch (InvalidPathException _) {
            return Optional.empty();
        }
    }

    /** The text {@link #escaped(Path)} wrote as a line, or empty for a line with another escape or half of one. */
    private static Optional<String> unescaped(String line) {
        var text = new StringBuilder();
        boolean escaping = false;
        for (char next : line.toCharArray()) {
            if (escaping) {
                if (next != ESCAPE && next != 'n') {
                    return Optional.empty();
                }
                text.append(next == 'n' ? '\n' : ESCAPE);
                escaping = false;
            } else if (next == ESCAPE) {
                escaping = true;
            } else {
                text.append(next);
            }
        }
        return escaping ? Optional.empty() : Optional.of(text.toString());
    }

    /**
     * The administration directories the addition of a branch left locked while it initialized the working tree at a
     * target: those whose {@code locked} file holds the text of {@link #create(Path, Path, String)}, whose
     * {@code gitdir} names the {@code .git} file of that target and whose {@code HEAD}, where it is written, names the
     * branch. An administration directory without {@code locked} or {@code gitdir} is not one of them. One whose
     * {@code HEAD} names another branch or a commit belongs to another addition to the same target, which may still
     * run, and is not one of them either; {@code HEAD} is the last file {@link #create(Path, Path, String)} writes
     * there, so an administration directory without it is one whose addition ended before.
     *
     * @param commonDir the common git directory
     * @param target    the canonical target directory of the addition
     * @param branchRef the full name of the branch of the addition
     * @return the administration directories, ordered by name
     * @throws IOException if the administration directories cannot be listed or inspected, or a present file cannot
     *                     be read
     */
    static List<Path> unfinished(Path commonDir, Path target, String branchRef) throws IOException {
        Path gitFile = target.resolve(Constants.DOT_GIT);
        var left = new ArrayList<Path>();
        for (Path admin : adminDirectories(commonDir)) {
            Optional<String> lock = readIfPresent(admin.resolve(LOCKED));
            Optional<String> gitdir = readIfPresent(admin.resolve(Constants.GITDIR_FILE));
            Optional<String> head = readIfPresent(admin.resolve(Constants.HEAD));
            if (lock.filter(INITIALIZING::equals).isPresent()
                    && gitdir.filter(named -> admin.resolve(named).normalize().equals(gitFile)).isPresent()
                    && head.map((REF_PREFIX + branchRef)::equals).orElse(true)) {
                left.add(admin);
            }
        }
        return left;
    }

    /**
     * Tells whether an administration directory can be removed, before anything of it or of its working tree is
     * deleted: its entries can be listed, and the process may write to it and to the directory that holds it. A
     * removal that cannot end so leaves everything, and with it what {@link #unfinished} finds the directory by. A
     * directory below it is not looked into.
     *
     * @param admin the administration directory
     * @throws IOException if the entries cannot be listed, a {@link NoSuchFileException} if the directory or the one
     *                     that holds it is gone, as after another release removed it, an
     *                     {@link AccessDeniedException} if the process may not write to one of the two
     */
    static void requireRemovable(Path admin) throws IOException {
        for (Path directory : List.of(Objects.requireNonNull(admin.getParent(), "parent"), admin)) {
            if (!Files.isWritable(directory)) {
                throw isPresent(directory) ? new AccessDeniedException(directory.toString())
                        : new NoSuchFileException(directory.toString());
            }
        }
        entries(admin);
    }

    /**
     * Deletes an administration directory {@link #unfinished} found, in an order that lets a deletion that fails be
     * repeated: every other entry before {@code gitdir}, and {@code locked} last. So while one of the other entries is
     * left, among them the {@code HEAD} by which the branch counts as checked out, {@link #unfinished} finds the
     * directory again; one that fails after {@code gitdir} is gone leaves a directory that names no working tree and
     * holds no branch.
     *
     * @param admin the administration directory
     * @throws IOException if an entry cannot be deleted
     */
    static void deleteUnfinished(Path admin) throws IOException {
        Path gitdir = admin.resolve(Constants.GITDIR_FILE);
        Path lock = admin.resolve(LOCKED);
        for (Path entry : entries(admin)) {
            if (!entry.equals(gitdir) && !entry.equals(lock)) {
                deleteTree(entry);
            }
        }
        Files.deleteIfExists(gitdir);
        Files.deleteIfExists(lock);
        Files.deleteIfExists(admin);
    }

    /**
     * Deletes the reservation file of a branch, whoever created it, with one atomic {@link Files#delete}, so of two
     * concurrent deletions exactly one reports it. The partial file a record of a claim may have left is deleted
     * before it, and nothing else.
     *
     * @param commonDir the common git directory
     * @param branchRef the full name of the branch, a valid reference name
     * @return whether a reservation was deleted; {@code false} if the branch had none
     * @throws IOException if the reservation file cannot be deleted
     */
    static boolean releaseBranch(Path commonDir, String branchRef) throws IOException {
        Path reservation = reservationFile(commonDir, branchRef);
        try {
            Files.deleteIfExists(partialOf(reservation));
            Files.delete(reservation);
            return true;
        } catch (NoSuchFileException _) {
            return false;
        }
    }

    /** The reservation file of a branch: named by the SHA-1 of its full name, so no caller string forms the name. */
    static Path reservationFile(Path commonDir, String branchRef) {
        var digest = Constants.newMessageDigest().digest(branchRef.getBytes(StandardCharsets.UTF_8));
        return commonDir.resolve(RESERVATION_PREFIX + ObjectId.fromRaw(digest).name() + ".lock");
    }

    static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, @Nullable IOException exc) throws IOException {
                if (exc != null) {
                    throw exc;
                }
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static String shortBranch(String ref) {
        return ref.startsWith(Constants.R_HEADS) ? ref.substring(Constants.R_HEADS.length()) : ref;
    }

    /**
     * Claims a new administration directory: {@code <base>/<name>}, else the first free {@code <base>/<name><n>}.
     * {@link Files#createDirectory} fails on an existing directory, so the claim and the test for a free name are one
     * atomic step and no other creation can take the same directory.
     */
    private static Path claimAdminDir(Path base, String name) throws IOException {
        Files.createDirectories(base);
        Path candidate = base.resolve(name);
        int suffix = 1;
        while (true) {
            try {
                return Files.createDirectory(candidate);
            } catch (FileAlreadyExistsException _) {
                candidate = base.resolve(name + suffix++);
            }
        }
    }

    /** Writes a file completely before it becomes visible under its name; a failed write leaves no partial file. */
    private static void write(Path file, String content) throws IOException {
        Path partial = partialOf(file);
        try {
            Files.writeString(partial, content + "\n");
            Files.move(partial, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            try {
                Files.deleteIfExists(partial);
            } catch (IOException cleanup) {
                e.addSuppressed(cleanup);
            }
            throw e;
        }
    }

    /** The file a file is written to before it is moved into place. */
    private static Path partialOf(Path file) {
        return file.resolveSibling(file.getFileName() + PARTIAL_SUFFIX);
    }

    private static String read(Path file) throws IOException {
        return Files.readString(file).trim();
    }
}
