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

import java.util.List;
import java.util.Optional;


import de.cuioss.git.document.core.GitIdentity;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.forms.DocumentTransitions.Result;
import de.cuioss.git.document.store.Binaries;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.StoreOutcome;
import org.jspecify.annotations.Nullable;

/**
 * The blob id a caller expects of the file of a document or entry (GDR-STORE-4), compared by a transition that moves
 * the state.
 * <p>
 * The state lies in the status file, so a transition that moves it may leave {@value DocumentLayout#DOCUMENT_FILE} as
 * it is, and a save of the store compares an expected blob id only at a path it writes. The transition
 * therefore compares the id itself: on every attempt, against the file on the tip the attempt commits on, before the
 * step is applied. A file that differs refuses the attempt, and the call ends as
 * {@link Result.Conflicting} with the path of the file. A transition that keeps the state, a stage operation
 * included, compares nothing here: it changes the file only through the draft, whose save compares it.
 * An instance belongs to one call and is not shared.
 */
final class ExpectedDocument {

    /** The detail of an expected blob id that is no full object id; it never carries the value. */
    static final String NOT_A_FULL_ID = "expectedBlobIds: not a full object id";

    private final String path;
    private final @Nullable String expected;
    private boolean differs;

    /**
     * Reads what a call expects of the file of its document or entry.
     *
     * @param call the transition
     */
    ExpectedDocument(TransitionCall call) {
        this.path = call.documentPath();
        boolean moves = call.stageOperation() == null
                && !call.transition().from().equals(call.transition().to());
        this.expected = moves ? call.change().expectedBlobIds().get(path) : null;
    }

    /**
     * Refuses a call one of whose expected paths is no path of a repository or one of whose expected blob ids is no full
     * object id, as a save of a draft does, for a call that saves no draft.
     *
     * @param call the transition
     * @return the passed-on {@link StoreOutcome#MALFORMED} with the detail {@value Binaries#INVALID_EXPECTED_PATH} or
     *         {@value #NOT_A_FULL_ID}, or empty when every path and every id is one
     */
    static Optional<Result> malformed(TransitionCall call) {
        if (!call.change().expectedBlobIds().keySet().stream().allMatch(RepositoryReader::isRepositoryPath)) {
            return Optional.of(new Result.NotPerformed(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                    Binaries.INVALID_EXPECTED_PATH));
        }
        for (String id : call.change().expectedBlobIds().values()) {
            if (!GitIdentity.isFullCommitId(id)) {
                return Optional.of(new Result.NotPerformed(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                        NOT_A_FULL_ID));
            }
        }
        return Optional.empty();
    }

    /**
     * A step that compares the expected blob id with the file on the tip of every attempt, refuses an attempt whose
     * file differs and applies the step otherwise.
     *
     * @param step the step of the save
     * @return the comparing step
     */
    SaveStep comparing(SaveStep step) {
        return attempt -> {
            @Nullable String id = expected;
            differs = id != null && !id.equalsIgnoreCase(CloneReader.blobId(attempt.tipContent(path)));
            return differs ? new SaveStep.Refusal() : step.apply(attempt);
        };
    }

    /**
     * The result of a save whose last attempt was refused because the file differs.
     *
     * @return {@link Result.Conflicting} with the path of the file, or {@code null} when the last attempt compared
     *         equal or compared nothing
     */
    @Nullable
    Result conflict() {
        return differs ? new Result.Conflicting(List.of(path)) : null;
    }
}
