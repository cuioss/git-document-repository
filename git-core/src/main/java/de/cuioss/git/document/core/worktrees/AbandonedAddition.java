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

/**
 * What an addition of a linked working tree on a branch left when its process ended before it rolled back, and the
 * removal of it (GDR-CORE-15). Such an addition leaves the reservation of its branch, which records the target it
 * claimed ({@link LinkedWorktrees#recordClaim}), and, depending on how far it came, the claim in the target, an empty
 * {@code .git} file, or the working tree it registered, locked with the text of {@link LinkedWorktrees#create}.
 * <p>
 * The removal undoes what the rollback of that addition would have undone, in an order that lets a failed removal be
 * repeated: the reservation is deleted last, a working tree before its administration directory, by which it is
 * found, and in each of the two the file that names the other one after everything else. Before anything is removed,
 * every administration directory it is about to remove is checked: one that holds {@code modules}, where git keeps
 * the repositories of the submodules of a linked working tree, refuses the release, as it refuses the removal of a
 * working tree, and one that cannot be removed fails it ({@link LinkedWorktrees#requireRemovable}).
 * <ul>
 * <li>An administration directory of the branch that names the recorded target and is still locked with the text of
 * the library is removed ({@link LinkedWorktrees#unfinished}, {@link LinkedWorktrees#deleteUnfinished}). One whose
 * {@code HEAD} names another branch or a commit is the one of another addition and is kept.</li>
 * <li>The files of the target are removed with it when the {@code .git} file of the target names that
 * administration directory: they are its working tree, also a file written there since. A {@code .git} file that
 * names another directory belongs to a working tree added there later, which is kept with everything in it.</li>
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
     * Removes what an addition of a branch left, and its reservation.
     *
     * @param commonDir the real common git directory
     * @param branchRef the full name of the branch, a valid reference name
     * @return how the release ended
     * @throws IOException if the reservation, an administration directory or a {@code .git} entry cannot be read, a
     *                     recorded path cannot be resolved, or a file cannot be deleted; the reservation is then kept
     */
    static Release release(Path commonDir, String branchRef) throws IOException {
        Optional<Claim> recorded;
        try {
            recorded = LinkedWorktrees.readClaim(LinkedWorktrees.reservationFile(commonDir, branchRef));
        } catch (NoSuchFileException _) {
            return Release.NO_RESERVATION;
        }
        if (recorded.isPresent() && isClaim(commonDir, recorded.get())
                && !remove(commonDir, recorded.get(), branchRef)) {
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
     * @return {@code false}, with nothing removed, if one of them holds the repository of a submodule
     */
    private static boolean remove(Path commonDir, Claim claim, String branchRef) throws IOException {
        Path target = claim.target();
        List<Path> left = LinkedWorktrees.unfinished(commonDir, target, branchRef);
        for (Path admin : left) {
            if (LinkedWorktrees.isPresent(admin.resolve(LinkedWorktrees.MODULES))) {
                return false;
            }
        }
        for (Path admin : left) {
            LinkedWorktrees.requireRemovable(admin);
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
     * Removes the empty {@code .git} file of the claim, and the directory the addition created once it is empty. A
     * target that is no directory any more, and a {@code .git} entry that is no empty file, are someone else's.
     */
    private static void removeClaim(Claim claim) throws IOException {
        Path target = claim.target();
        if (!Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        Path gitFile = target.resolve(Constants.DOT_GIT);
        try {
            var attributes = Files.readAttributes(gitFile, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (attributes.isRegularFile() && attributes.size() == 0) {
                Files.delete(gitFile);
            }
        } catch (NoSuchFileException _) {
            // the claim is gone already, as after a release that failed after it removed the claim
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
