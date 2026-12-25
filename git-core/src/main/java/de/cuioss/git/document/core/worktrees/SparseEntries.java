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
import java.util.ArrayList;
import java.util.List;


import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheBuilder;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.Repository;

/**
 * The index entries of a sparse checkout that the working tree deliberately does not hold (GDR-CORE-13). Git marks
 * such an entry in the index (the flag {@code skip-worktree}, git-sparse-checkout(1)), and JGit 8.0.0 reads the mark
 * ({@code DirCacheEntry.isSkipWorkTree}) and has no setter for it.
 * <p>
 * JGit 8.0.0 {@code AddCommand.call} does not look at the mark: where the working tree holds no file and deletions are
 * staged, it leaves the entry out of the index it builds, whatever the entry is marked with, except a gitlink. A
 * commit of every change would so delete every file outside the sparse checkout. {@link #putBack} therefore writes
 * every marked entry the staging dropped back into the index, as it was read before the staging, mark included.
 */
final class SparseEntries {

    /** The detail of a listed path the index marks as outside the sparse checkout. */
    static final String OUTSIDE = "outside the sparse checkout";

    /**
     * The detail of a commit of every change whose working tree holds a file where a marked entry needs a directory,
     * or a directory where a marked entry is a file, so that the entry cannot be put back.
     */
    static final String COLLISION = "sparse checkout: a path of the working tree collides with an entry outside it";

    private SparseEntries() {
    }

    /**
     * Puts back the marked entries the staging dropped. An entry is dropped only when the working tree holds no file
     * at its path, so a marked entry whose file is present is staged like every other one and is not touched here.
     * Nothing is written when no marked entry was dropped, or when one cannot be put back.
     *
     * @param before the index as it was before the staging
     * @return {@code false} when the staged index holds an entry at a parent path of a dropped entry or below its
     *         path, so that both cannot be in one index; the index is then left as the staging wrote it
     * @throws IOException if the index cannot be read, locked or written
     */
    static boolean putBack(Repository repository, DirCache before) throws IOException {
        DirCache staged = repository.lockDirCache();
        try {
            List<DirCacheEntry> dropped = dropped(before, staged);
            if (dropped.isEmpty()) {
                return true;
            }
            for (DirCacheEntry entry : dropped) {
                if (collides(staged, entry.getPathString())) {
                    return false;
                }
            }
            DirCacheBuilder builder = staged.builder();
            for (int i = 0; i < staged.getEntryCount(); i++) {
                builder.add(staged.getEntry(i));
            }
            dropped.forEach(builder::add);
            ListedPaths.write(builder);
            return true;
        } finally {
            staged.unlock();
        }
    }

    /**
     * Puts the marked entries back as {@link #putBack(Repository, DirCache)} does, and writes the index back as it
     * was before the staging when they cannot be put back: for a collision, and for an index that cannot be locked
     * or written, so that the staged deletions of the marked entries are not left for a later commit.
     *
     * @param before the index as it was before the staging
     * @return {@code false} for a collision, the index then as it was before the staging
     * @throws IOException if the index cannot be read, locked or written. The index was then written back as it was
     *                     before the staging, unless that failed too: the failure of that write is suppressed in the
     *                     exception, and the index holds what the staging wrote
     */
    static boolean putBackOrRestore(Repository repository, DirCache before) throws IOException {
        try {
            if (putBack(repository, before)) {
                return true;
            }
            ListedPaths.restore(repository, before);
            return false;
        } catch (IOException e) {
            restoreAfter(repository, before, e);
            throw e;
        }
    }

    /**
     * Puts the marked entries back after a failure that follows the staging, as
     * {@link #putBackOrRestore(Repository, DirCache)} does; a failure of that is added to the given one as
     * suppressed. An index without a marked entry stays as the staging wrote it.
     */
    static void putBackAfter(Repository repository, DirCache before, IOException failure) {
        try {
            putBackOrRestore(repository, before);
        } catch (IOException e) {
            failure.addSuppressed(e);
        }
    }

    /** Writes the index back as it was, adding a failure of that write to the given one as suppressed. */
    private static void restoreAfter(Repository repository, DirCache before, IOException failure) {
        try {
            ListedPaths.restore(repository, before);
        } catch (IOException e) {
            failure.addSuppressed(e);
        }
    }

    /** The marked entries of the index before the staging that the staged index holds at no stage. */
    private static List<DirCacheEntry> dropped(DirCache before, DirCache staged) {
        var dropped = new ArrayList<DirCacheEntry>();
        for (int i = 0; i < before.getEntryCount(); i++) {
            DirCacheEntry entry = before.getEntry(i);
            if (entry.isSkipWorkTree() && staged.findEntry(entry.getPathString()) < 0) {
                dropped.add(entry);
            }
        }
        return dropped;
    }

    /** Whether the staged index holds an entry at a parent path of the path, or below the path. */
    private static boolean collides(DirCache staged, String path) {
        if (staged.getEntriesWithin(path).length > 0) {
            return true;
        }
        for (int end = path.lastIndexOf('/'); end > 0; end = path.lastIndexOf('/', end - 1)) {
            if (staged.findEntry(path.substring(0, end)) >= 0) {
                return true;
            }
        }
        return false;
    }
}
