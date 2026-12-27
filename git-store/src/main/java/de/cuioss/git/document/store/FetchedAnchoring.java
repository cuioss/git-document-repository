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
import java.util.regex.Pattern;


import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * Tells when a fetch removed or set back a reference of the anchoring (GDR-STORE-16, GDR-STORE-17): a checkpoint tag
 * is never moved or deleted, and the notes reference of a provider only moves forward, so a fetch that mirrors
 * anything else shows that somebody removed evidence on the remote. The next due check then proves the affected
 * subjects again with the time of that day, and the fetch is the one place that still sees the earlier state.
 * <p>
 * A checkpoint tag that existed and is gone or points elsewhere, and a notes reference below
 * {@code refs/notes/anchors/} that is gone or whose new commit does not have the earlier one among its first parents,
 * is logged as WARN {@code GIT_STORE-120} with the alias and the reference, which names a checkpoint number or a
 * provider id and nothing else; a notes reference of another form of name is logged without that name
 * ({@link #named}). A notes reference whose commits cannot be read is logged too, since the move cannot be shown to
 * continue the earlier notes. A reference that is created or moves forward is not.
 * <p>
 * The caller reports the updates of a fetch that succeeded. A fetch that ends as a failure answers no updates, so
 * what it had moved by then is not logged; the verification ({@link AnchorVerification}) does not depend on it.
 */
final class FetchedAnchoring {

    /** The name a notes reference outside the form of a provider id is logged by. */
    static final String OTHER_NOTES = StoreReferences.ANCHOR_NOTES + "<a name of another form>";

    /** The form of a provider id, the last part of a notes reference that is logged as it is. */
    private static final Pattern PROVIDER_NAME = Pattern.compile("[a-z0-9-]+");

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
                LOGGER.warn(GitStoreLogMessages.WARN.ANCHORING_REFERENCE_SET_BACK, alias, named(update.ref()));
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
     * The name a reference is logged by. A checkpoint tag carries a number. A notes reference is named in full only
     * when its last part has the form of a provider id ({@link AnchorProvider#id()}, {@code [a-z0-9-]+}): a name
     * outside that form is no provider's, so a writer of the remote chose it, and it may hold what no log line carries
     * (GDR-NFR-3), an address for one. It is logged as {@value #OTHER_NOTES}. The form is all this rule checks: a name
     * within it is logged as it is, whoever created the reference.
     */
    static String named(String ref) {
        if (!ref.startsWith(StoreReferences.ANCHOR_NOTES)
                || PROVIDER_NAME.matcher(ref.substring(StoreReferences.ANCHOR_NOTES.length())).matches()) {
            return ref;
        }
        return OTHER_NOTES;
    }

    /**
     * Whether the earlier notes commit is on the first-parent chain of the new one, which is the history the
     * verification reads the proofs along ({@link AnchorVerification}): an earlier tip that is reachable through
     * another parent only is not continued. A commit that cannot be read, a malformed one included
     * ({@link RepositoryReader}), continues nothing.
     */
    private static boolean continues(Repository repository, String before, String after) {
        ObjectId earlier = ObjectId.fromString(before);
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            RevCommit commit = RepositoryReader.parseCommit(walk, ObjectId.fromString(after));
            while (!commit.equals(earlier)) {
                if (commit.getParentCount() == 0) {
                    return false;
                }
                commit = RepositoryReader.parseCommit(walk, commit.getParent(0));
            }
            return true;
        } catch (IOException e) {
            LOGGER.debug("The notes commits of a fetch cannot be compared: %s", e.getClass().getSimpleName());
            return false;
        }
    }
}
