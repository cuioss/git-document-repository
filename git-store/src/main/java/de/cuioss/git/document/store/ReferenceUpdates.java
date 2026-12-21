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


import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * Runs a reference update of the clone with the objects it parses read through the one reader.
 * <p>
 * Checked against JGit 7.8.1.202611041320-r ({@code RefUpdate.updateImpl}): {@code RefUpdate.update} and
 * {@code RefUpdate.delete} parse the object the reference stands on ({@code safeParseOld}) and the new one
 * ({@code safeParseNew}) with {@code RevWalk.parseAny}, the force flag notwithstanding, so a commit JGit cannot load or
 * parse would escape the update as its unchecked failure, such as {@code LargeObjectException} or
 * {@code ArrayIndexOutOfBoundsException}. Both are parsed first through {@link RepositoryReader#parseAny} on the walk
 * the update then borrows: a commit JGit cannot read becomes the {@code CorruptObjectException} every other read of the
 * store ends with, and the update finds both parsed in the walk's pool, which {@code RevWalk.parseAny} does not parse
 * again. A missing object is left to the update, which treats it as JGit does: {@code safeParseOld} reads a missing old
 * object as none, {@code safeParseNew} returns {@code REJECTED_MISSING_OBJECT}. The object the reference stands on is
 * read just before the update; one that another writer of the clone puts there in between is not parsed first.
 */
final class ReferenceUpdates {

    private static final CuiLogger LOGGER = new CuiLogger(ReferenceUpdates.class);

    private ReferenceUpdates() {
        // static members only
    }

    /**
     * Updates or deletes a reference, its current, expected old and new object parsed first through the one reader.
     *
     * @param repository the repository of the reference
     * @param walk       the walk the update borrows, over the reader the caller reads the clone with
     * @param update     the prepared update
     * @param delete     whether the reference is deleted rather than updated
     * @return the result of the update
     * @throws org.eclipse.jgit.errors.CorruptObjectException if JGit cannot load or parse one of the objects
     * @throws IOException                                    as {@code RefUpdate.update} or {@code RefUpdate.delete}
     */
    static RefUpdate.Result run(Repository repository, RevWalk walk, RefUpdate update, boolean delete)
            throws IOException {
        Ref current = repository.exactRef(update.getName());
        parsedFirst(walk, current == null ? null : current.getObjectId());
        parsedFirst(walk, update.getExpectedOldObjectId());
        if (!delete) {
            parsedFirst(walk, update.getNewObjectId());
        }
        return delete ? update.delete(walk) : update.update(walk);
    }

    /** Parses an object of a reference update through the one reader; nothing for none or a missing object. */
    private static void parsedFirst(RevWalk walk, @Nullable ObjectId id) throws IOException {
        if (id == null || ObjectId.zeroId().equals(id)) {
            return;
        }
        try {
            RepositoryReader.parseAny(walk, id);
        } catch (MissingObjectException e) {
            // RefUpdate.safeParseOld and safeParseNew of JGit 7.8.1 read a missing object themselves
            LOGGER.debug("An object of a reference update is missing: %s", e.getClass().getSimpleName());
        }
    }
}
