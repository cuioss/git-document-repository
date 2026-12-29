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
package de.cuioss.git.document.forms;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RepositoryReader.PathChange;
import de.cuioss.git.document.forms.CloneReader.ReadFailure;
import de.cuioss.git.document.forms.TransitionGuards.Refused;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;

/**
 * The files a call may write (GDR-FORMS-22): those below the directory of the document or entry it names, outside the
 * directory reserved to the library there ({@link DocumentLayout#isReserved}). The checks of a call read the directory
 * of its document only, so a file outside it would be saved without the frozen state, the rights, the reviewed commit
 * and the four-eyes rule of the document it belongs to. A file of the reserved directory is no content, so none of
 * those rules would see a caller's change of it.
 * <p>
 * A call is checked at three points: its own edits as it passes them ({@link #edits}), the files the draft of its
 * caller changes, before anything is written ({@link #draft}), and what an attempt of its save changes on the tip
 * ({@link #attempt}), so that a file written into the draft after the second check does not slip past. The edits a
 * save step returns, the counter of a numbered kind, the moved files of a new entry and what it writes below the
 * reserved directory, are the library's own and in none of the three.
 * <p>
 * A refusal is the passed-on {@link StoreOutcome#MALFORMED}, its detail naming the rule and no path (GDR-NFR-3).
 */
final class OwnFiles {

    /** The detail of a call whose edits name a path outside the directory. */
    static final String FOREIGN_EDIT = "edits: a path outside the directory of the document";

    /** The detail of a call whose caller's draft changes a file outside the directory. */
    static final String FOREIGN_DRAFT = "draft: a changed file outside the directory of the document";

    /** The detail of a call whose edits name a path in the reserved directory of the document or entry. */
    static final String RESERVED_EDIT = "edits: a path below the reserved directory of the document";

    /** The detail of a call whose caller's draft changes a file in the reserved directory of the document or entry. */
    static final String RESERVED_DRAFT = "draft: a changed file below the reserved directory of the document";

    private OwnFiles() {
    }

    /**
     * Checks the edits of a call.
     *
     * @param edits     the edits, as the caller passed them
     * @param directory the directory of the document or entry the call names
     * @return the refusal of an edit outside the directory or in its reserved directory, a deletion included, or empty
     */
    static Optional<Refused> edits(List<GitTreeEdit> edits, String directory) {
        if (!edits.stream().allMatch(edit -> isBelow(edit.path(), directory))) {
            return Optional.of(refused(FOREIGN_EDIT));
        }
        return edits.stream().noneMatch(edit -> DocumentLayout.isReserved(edit.path(), directory)) ? Optional.empty()
                : Optional.of(refused(RESERVED_EDIT));
    }

    /**
     * Checks the files the draft of a caller changes, counted from the commit a save counts them from
     * ({@link CloneReader#startCommit}); every file of a draft that shares no commit with the branch is one.
     *
     * @param clone     the reader of the writer's bare clone
     * @param named     the full name of the draft reference, as the store names it
     * @param branch    the full name of the branch of the document or entry
     * @param directory the directory of the document or entry the call names
     * @return the refusal of a draft that changes, adds or deletes a file outside the directory or in its reserved
     *         directory, the outcome of a draft reference that cannot be named passed on, or empty, also for a caller
     *         without a draft
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    static Optional<Refused> draft(CloneReader clone, StoreResult<String> named, String branch, String directory) {
        if (!named.isOk()) {
            return Optional.of(new Refused(FormsResult.passOn(named).outcome(),
                    Objects.requireNonNull(named.detail(), "a non-success names its problem")));
        }
        String draft = Objects.requireNonNull(named.value());
        Optional<String> written = clone.tip(draft);
        if (written.isEmpty()) {
            return Optional.empty();
        }
        String tip = written.get();
        List<String> changed = clone.startCommit(draft, tip, branch)
                .map(start -> clone.changes(start, tip).stream().map(PathChange::path).toList())
                .orElseGet(() -> clone.savedCommit(tip).paths(""));
        if (!changed.stream().allMatch(path -> isBelow(path, directory))) {
            return Optional.of(refused(FOREIGN_DRAFT));
        }
        return changed.stream().noneMatch(path -> DocumentLayout.isReserved(path, directory)) ? Optional.empty()
                : Optional.of(refused(RESERVED_DRAFT));
    }

    /**
     * Checks what an attempt of a save changes on the tip it commits on, before the step adds its own edits: the blob
     * id and the mode of every file outside the directory, and of every file in its reserved directory, must be those
     * of the tip. The view of an attempt names no changed paths, so every file of the tree is listed, and none is read.
     *
     * @param attempt   the attempt
     * @param directory the directory of the document or entry the call names
     * @return the refusal of an attempt that changes, adds or deletes a file outside the directory or in its reserved
     *         directory, or empty
     */
    static Optional<Refused> attempt(SaveStep.Attempt attempt, String directory) {
        Map<String, String> tipBlobIds = attempt.tipBlobIds("");
        Map<String, String> blobIds = attempt.blobIds("");
        Map<String, GitTreeEdit.Mode> tipModes = attempt.tipModes("");
        Map<String, GitTreeEdit.Mode> modes = attempt.modes("");
        if (!outside(tipBlobIds, directory).equals(outside(blobIds, directory))
                || !outside(tipModes, directory).equals(outside(modes, directory))) {
            return Optional.of(refused(FOREIGN_DRAFT));
        }
        boolean untouched = reserved(tipBlobIds, directory).equals(reserved(blobIds, directory))
                && reserved(tipModes, directory).equals(reserved(modes, directory));
        return untouched ? Optional.empty() : Optional.of(refused(RESERVED_DRAFT));
    }

    /** The entries of the files outside a directory. */
    private static <V> Map<String, V> outside(Map<String, V> files, String directory) {
        Map<String, V> outside = new HashMap<>(files);
        outside.keySet().removeIf(path -> isBelow(path, directory));
        return outside;
    }

    /** The entries of the files in the reserved directory of a document or entry. */
    private static <V> Map<String, V> reserved(Map<String, V> files, String directory) {
        Map<String, V> reserved = new HashMap<>(files);
        reserved.keySet().removeIf(path -> !DocumentLayout.isReserved(path, directory));
        return reserved;
    }

    private static boolean isBelow(String path, String directory) {
        return path.startsWith(directory + "/");
    }

    private static Refused refused(String detail) {
        return new Refused(new FormsResult.PassedOn(StoreOutcome.MALFORMED), detail);
    }
}
