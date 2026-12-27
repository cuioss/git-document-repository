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

import java.io.IOException;
import java.util.List;
import java.util.Objects;


import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * Tells when a fetch removed or set back a reference of the anchoring (GDR-STORE-16, GDR-STORE-17): a checkpoint tag
 * is never moved or deleted, and the notes reference of a provider only moves forward, so a fetch that mirrors
 * anything else shows that somebody removed evidence on the remote. The next due check then proves the affected
 * subjects again with the time of that day, and the fetch is the one place that still sees the earlier state.
 * <p>
 * A checkpoint tag that existed and is gone or points elsewhere, and a notes reference below
 * {@code refs/notes/anchors/} that is gone or whose new commit does not have the earlier one in its history, is logged
 * as WARN {@code GIT_STORE-120} with the alias and the reference, which names a checkpoint number or a provider id and
 * nothing else. A notes reference whose commits cannot be read is logged too, since the move cannot be shown to
 * continue the earlier notes. A reference that is created or moves forward is not.
 */
final class FetchedAnchoring {

    private static final CuiLogger LOGGER = new CuiLogger(FetchedAnchoring.class);

    private FetchedAnchoring() {
    }

    /**
     * Logs every reference of the anchoring a fetch removed or set back.
     *
     * @param repository the clone the fetch wrote
     * @param alias      the alias of the repository
     * @param updates    the updated references of the fetch; {@code null} for none
     * @throws NullPointerException if {@code repository} or {@code alias} is {@code null}
     */
    static void report(Repository repository, String alias, @Nullable List<RepositoryOperations.RefUpdate> updates) {
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(alias, "alias");
        if (updates == null) {
            return;
        }
        for (RepositoryOperations.RefUpdate update : updates) {
            @Nullable String before = update.oldId();
            if (before != null && !before.equals(update.newId()) && setBack(repository, update.ref(), before,
                    update.newId())) {
                LOGGER.warn(GitStoreLogMessages.WARN.ANCHORING_REFERENCE_SET_BACK, alias, update.ref());
            }
        }
    }

    /** Whether the change of a reference that existed removes or sets back a reference of the anchoring. */
    private static boolean setBack(Repository repository, String ref, String before, @Nullable String after) {
        if (StoreReferences.checkpointNumber(ref).isPresent()) {
            return true;
        }
        if (!ref.startsWith(StoreReferences.ANCHOR_NOTES)) {
            return false;
        }
        return after == null || !continues(repository, before, after);
    }

    /**
     * Whether the earlier notes commit is in the history of the new one; a commit that cannot be read, a malformed
     * one included ({@link RepositoryReader}), continues nothing.
     */
    private static boolean continues(Repository repository, String before, String after) {
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            return RepositoryReader.isMergedInto(walk, RepositoryReader.parseCommit(walk, ObjectId.fromString(before)),
                    RepositoryReader.parseCommit(walk, ObjectId.fromString(after)));
        } catch (IOException e) {
            LOGGER.debug("The notes commits of a fetch cannot be compared: %s", e.getClass().getSimpleName());
            return false;
        }
    }
}
