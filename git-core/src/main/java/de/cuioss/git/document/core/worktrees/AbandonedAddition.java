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
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.Optional;


import de.cuioss.git.document.core.worktrees.LinkedWorktrees.Claim;
import lombok.experimental.UtilityClass;
import org.eclipse.jgit.lib.Constants;
import org.jspecify.annotations.Nullable;

/**
 * What an addition of a linked working tree on a branch left when its process ended before it rolled back, and the
 * removal of it (GDR-CORE-15). Such an addition leaves the reservation of its branch, which records the target it
 * claimed ({@link LinkedWorktrees#recordClaim}), and, depending on how far it came, the claim in the target, an empty
 * {@code .git} file, or the working tree it registered, locked with the text of {@link LinkedWorktrees#create}.
 * <p>
 * The removal undoes what the rollback of that addition would have undone, in an order that lets a failed removal be
 * repeated: the reservation is deleted last, a working tree before its administration directory, by which it is
 * found, and in each of the two the file that names the other one after everything else. Before anything is removed,
 * every administration directory it is about to remove is checked. One whose working tree holds the repository of a
 * submodule refuses the release by the rule that refuses the removal of a working tree ({@link SubmoduleRule}): its
 * directory {@code modules}, where git keeps the repositories of the submodules of a linked working tree, and, where
 * the files of the working tree are to be removed, a submodule of its index whose directory holds a {@code .git}
 * entry. A working tree whose checkout wrote no index names no submodule; every directory below its root that holds
 * a {@code .git} entry then counts as one. An administration directory that cannot
 * be removed fails the release ({@link LinkedWorktrees#requireRemovable}).
 * <ul>
 * <li>An administration directory of the branch that names the recorded target and is still locked with the text of
 * the library is removed ({@link LinkedWorktrees#unfinished}, {@link LinkedWorktrees#deleteUnfinished}). One whose
 * {@code HEAD} names another branch or a commit is the one of another addition and is kept.</li>
 * <li>The files of the target are removed with it when the {@code .git} file of the target names that
 * administration directory: they are its working tree, also a file written there since. A {@code .git} file that
 * names another directory belongs to a working tree added there later, which is kept with everything in it.</li>
 * <li>The partial file beside the {@code .git} file of the target is removed while that {@code .git} file is the
 * empty claim and the partial file holds the line that names one of those administration directories, or a start of
 * it: the addition ended between the write of that file and its move over the claim
 * ({@link LinkedWorktrees#deletePartialGitFile}). Its name and that content are the addition's until the release:
 * nothing records who wrote the file. It is removed before the administration directory it names.</li>
 * <li>The claim is removed: the {@code .git} file of the target when it is an empty file, and the target directory
 * when the addition created it and it is then empty. Whatever else the directory holds was written by someone else
 * and is kept.</li>
 * <li>Nothing but the reservation is removed when it records no claim, or one that does not pass the guards of an
 * addition any more: a root that is not the main working tree of this repository, a root or a target that is not
 * its own canonical path, a target that is not inside the root or is the root, or one that lies in the git
 * directory.</li>
 * </ul>
 * The branch the addition created is kept: no file records that the addition created it.
 */
@UtilityClass
final class AbandonedAddition {

    /** How a release ended. */
    enum Release {

        /** The reservation is deleted, with what its addition left. */
        RELEASED,

        /** The branch had no reservation. */
        NO_RESERVATION,

        /** The working tree the addition left holds the repository of a submodule: nothing is removed. */
        HOLDS_SUBMODULE
    }

    /**
     * The rule by which a linked working tree holds the repository of a submodule and is therefore kept: the one rule
     * of a removal, which a release applies to the working tree an addition left.
     */
    @FunctionalInterface
    interface SubmoduleRule {

        /**
         * Tells whether a working tree holds the repository of a submodule.
         *
         * @param admin the administration directory of the working tree
         * @param tree  the real root of the working tree when its files are about to be removed, or {@code null}
         *              when only the administration directory is
         * @return whether it holds one
         * @throws IOException if a directory cannot be inspected or the index of the working tree cannot be read
         */
        boolean holdsRepository(Path admin, @Nullable Path tree) throws IOException;
    }

    /**
     * Removes what an addition of a branch left, and its reservation. A release that finds an entry it was about to
     * inspect or remove gone reads once more what is left, from the reservation on: another release removed that
     * entry while this one ran. It then finds no reservation, or removes the rest and competes for the reservation,
     * whose deletion is atomic. An entry that is gone on that second reading too fails the release.
     *
     * @param commonDir the real common git directory
     * @param branchRef the full name of the branch, a valid reference name
     * @param rule      the rule of a removal that keeps a working tree with the repository of a submodule
     * @return how the release ended
     * @throws IOException if the reservation, an administration directory, a {@code .git} entry or the index of the
     *                     working tree cannot be read, a recorded path cannot be resolved, or a file cannot be
     *                     deleted; the reservation is then kept
     */
    static Release release(Path commonDir, String branchRef, SubmoduleRule rule) throws IOException {
        try {
            return releaseOnce(commonDir, branchRef, rule);
        } catch (NoSuchFileException _) {
            return releaseOnce(commonDir, branchRef, rule);
        }
    }

    /** Reads the reservation of a branch, removes what its addition left and deletes it. */
    private static Release releaseOnce(Path commonDir, String branchRef, SubmoduleRule rule) throws IOException {
        Optional<Claim> recorded;
        try {
            recorded = LinkedWorktrees.readClaim(LinkedWorktrees.reservationFile(commonDir, branchRef));
        } catch (NoSuchFileException _) {
            return Release.NO_RESERVATION;
        }
        if (recorded.isPresent() && isClaim(commonDir, recorded.get())
                && !remove(commonDir, recorded.get(), branchRef, rule)) {
            return Release.HOLDS_SUBMODULE;
        }
        return LinkedWorktrees.releaseBranch(commonDir, branchRef) ? Release.RELEASED : Release.NO_RESERVATION;
    }

    /**
     * Whether a recorded claim still passes the guards an addition applies: its root is the main working tree of the
     * repository, by the {@code .git} entry of the root and not by the place of the git directory, which may lie
     * apart from it, and its target lies inside the root and outside the git directory.
     */
    private static boolean isClaim(Path commonDir, Claim claim) throws IOException {
        Path root = claim.root();
        Path target = claim.target();
        return target.startsWith(root) && !target.equals(root) && !target.startsWith(commonDir)
                && JGitWorktreeOperations.canonical(root).equals(root)
                && JGitWorktreeOperations.canonical(target).equals(target)
                && LinkedWorktrees.namesGitDirectory(root, commonDir);
    }

    /**
     * Removes what the addition of a claim left, after every administration directory it is about to remove passed
     * its checks.
     *
     * @return {@code false}, with nothing removed, if the working tree of one of them holds the repository of a
     *         submodule
     */
    private static boolean remove(Path commonDir, Claim claim, String branchRef, SubmoduleRule rule)
            throws IOException {
        Path target = claim.target();
        List<Path> left = LinkedWorktrees.unfinished(commonDir, target, branchRef);
        for (Path admin : left) {
            Path tree = LinkedWorktrees.namesGitDirectory(target, admin) ? target : null;
            if (rule.holdsRepository(admin, tree) || tree != null && holdsUnindexedRepository(admin, tree)) {
                return false;
            }
        }
        for (Path admin : left) {
            LinkedWorktrees.requireRemovable(admin);
        }
        if (!left.isEmpty() && holdsClaim(target)) {
            LinkedWorktrees.deletePartialGitFile(target, left);
        }
        for (Path admin : left) {
            if (LinkedWorktrees.namesGitDirectory(target, admin)) {
                removeTree(target);
            }
            LinkedWorktrees.deleteUnfinished(admin);
        }
        removeClaim(claim);
        return true;
    }

    /**
     * Whether a working tree whose checkout wrote no index holds a repository. JGit 8.0.0 {@code DirCacheCheckout}
     * writes the index after the files of the working tree, the directories of its submodules among them
     * ({@code doCheckout}), so an addition that ended during its checkout left no index that names its submodules.
     * Every directory below the root that holds a {@code .git} entry is then taken for one.
     */
    private static boolean holdsUnindexedRepository(Path admin, Path tree) throws IOException {
        return !LinkedWorktrees.isPresent(admin.resolve(LinkedWorktrees.INDEX)) && holdsRepositoryBelow(tree);
    }

    /**
     * Whether a directory below the given one, at any depth, holds a {@code .git} entry. A symbolic link is not
     * followed, as no removal follows one, and one named {@code .git} is such an entry wherever it leads.
     *
     * @throws IOException if a directory cannot be listed or an entry cannot be inspected
     */
    private static boolean holdsRepositoryBelow(Path directory) throws IOException {
        for (Path entry : LinkedWorktrees.entries(directory)) {
            if (Files.readAttributes(entry, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isDirectory()
                    && (LinkedWorktrees.isPresent(entry.resolve(Constants.DOT_GIT), LinkOption.NOFOLLOW_LINKS)
                    || holdsRepositoryBelow(entry))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Removes the files of a working tree whose {@code .git} file names the administration directory of the
     * addition. That file is deleted last: while a file of the working tree is left, it still says whose it is.
     */
    private static void removeTree(Path target) throws IOException {
        Path gitFile = target.resolve(Constants.DOT_GIT);
        for (Path entry : LinkedWorktrees.entries(target)) {
            if (!entry.equals(gitFile)) {
                LinkedWorktrees.deleteTree(entry);
            }
        }
        Files.deleteIfExists(gitFile);
    }

    /**
     * Whether a target still holds the claim of an addition: a directory whose {@code .git} entry is an empty file.
     * A target that is no directory any more, one without the entry, as after a release that failed after it removed
     * the claim, and a {@code .git} entry that is no empty file are someone else's.
     */
    private static boolean holdsClaim(Path target) throws IOException {
        if (!Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        try {
            var attributes = Files.readAttributes(target.resolve(Constants.DOT_GIT), BasicFileAttributes.class,
                    LinkOption.NOFOLLOW_LINKS);
            return attributes.isRegularFile() && attributes.size() == 0;
        } catch (NoSuchFileException _) {
            return false;
        }
    }

    /**
     * Removes the empty {@code .git} file of the claim, and the directory the addition created once it is empty. A
     * target that is no directory any more, and a {@code .git} entry that is no empty file, are someone else's.
     */
    private static void removeClaim(Claim claim) throws IOException {
        Path target = claim.target();
        if (!Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (holdsClaim(target)) {
            Files.delete(target.resolve(Constants.DOT_GIT));
        }
        if (claim.createdDirectory()) {
            try {
                Files.deleteIfExists(target);
            } catch (DirectoryNotEmptyException _) {
                // someone else wrote into the directory: it is kept
            }
        }
    }
}
