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
 * repeated: the reservation is deleted last, and a working tree before its administration directory, by which it is
 * found.
 * <ul>
 * <li>A registered working tree of the branch at the recorded target that is still locked with the text of the
 * library is removed as the rollback removes it: the target directory when the addition created it, else everything
 * in it, then the administration directory. That includes a file written there since. A working tree at the target
 * whose {@code HEAD} names another branch or a commit is the one of another addition and is kept, with the claim it
 * holds ({@link LinkedWorktrees#unfinished}).</li>
 * <li>Without a registered working tree locked with that text, the claim is removed: the {@code .git} file of the
 * target when it is an empty file, and the target directory when the addition created it and it is then empty.
 * Whatever else the directory holds was written by someone else and is kept.</li>
 * <li>Nothing but the reservation is removed when it records no claim, or one whose target does not pass the guards
 * of an addition any more: a target that is not its own canonical path, that is not inside the main working tree or
 * is its root, or that lies in the git directory.</li>
 * </ul>
 * The branch the addition created is kept: no file records that the addition created it.
 */
@UtilityClass
final class AbandonedAddition {

    /**
     * Removes what an addition of a branch left, and its reservation.
     *
     * @param commonDir the real common git directory
     * @param mainRoot  the real root of the main working tree, {@code null} for a repository without one, in which no
     *                  addition claims a target
     * @param branchRef the full name of the branch, a valid reference name
     * @return whether a reservation was deleted; {@code false} if the branch had none
     * @throws IOException if the reservation or an administration directory cannot be read, the recorded target cannot
     *                     be resolved, or a file cannot be deleted; the reservation is then kept
     */
    static boolean release(Path commonDir, @Nullable Path mainRoot, String branchRef) throws IOException {
        Optional<Claim> recorded;
        try {
            recorded = LinkedWorktrees.readClaim(LinkedWorktrees.reservationFile(commonDir, branchRef));
        } catch (NoSuchFileException _) {
            return false;
        }
        if (recorded.isPresent() && mainRoot != null && isTarget(commonDir, mainRoot, recorded.get().target())) {
            remove(commonDir, recorded.get(), branchRef);
        }
        return LinkedWorktrees.releaseBranch(commonDir, branchRef);
    }

    /** Whether a recorded target still passes the guards an addition applies to its target. */
    private static boolean isTarget(Path commonDir, Path mainRoot, Path target) throws IOException {
        return JGitWorktreeOperations.canonical(target).equals(target) && target.startsWith(mainRoot)
                && !target.equals(mainRoot) && !target.startsWith(commonDir);
    }

    private static void remove(Path commonDir, Claim claim, String branchRef) throws IOException {
        List<Path> registered = LinkedWorktrees.unfinished(commonDir, claim.target(), branchRef);
        if (registered.isEmpty()) {
            removeClaim(claim);
            return;
        }
        removeTree(claim);
        for (Path admin : registered) {
            LinkedWorktrees.deleteTree(admin);
        }
    }

    /** Removes the working tree of the addition as its rollback does. */
    private static void removeTree(Claim claim) throws IOException {
        Path target = claim.target();
        if (claim.createdDirectory()) {
            LinkedWorktrees.deleteTree(target);
            return;
        }
        if (!Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        List<Path> held;
        try (var entries = Files.list(target)) {
            held = entries.toList();
        }
        for (Path entry : held) {
            LinkedWorktrees.deleteTree(entry);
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
