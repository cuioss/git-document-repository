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

import java.util.Objects;


import de.cuioss.git.document.core.GitIdentity;

/**
 * A version of a document or numbered entry, created by finalizing it (GDR-STORE-6): the version commit on
 * {@code main} and the reference that stores the version on the remote, a Git tag.
 * <p>
 * A finalize that completes an {@link StoreOutcome#INCOMPLETE} one only pushes the missing reference of the version
 * commit written before; the working or collection branch may have moved on since that commit, and the version then
 * does not hold the latest saved state of the document. {@link #newerSaveExists()} reports that case, so the caller
 * can finalize again.
 *
 * @param reference       the full name of the reference that stores the version, the Git tag
 *                        {@code refs/tags/<collection>/<id>/v<n>}
 * @param commitId        the full id of the version commit the reference points at
 * @param number          the number {@code n} of the version, counted from 1 per document or entry
 * @param newerSaveExists whether the working or collection branch moved on since the finalized commit, so a newer
 *                        save exists; only a finalize that pushed the missing reference of an earlier, incomplete
 *                        finalize can report {@code true}
 * @since 0.1
 */
public record Version(String reference, String commitId, int number, boolean newerSaveExists) {

    /**
     * Checks the components.
     *
     * @param reference       the full name of the reference that stores the version
     * @param commitId        the full id of the version commit
     * @param number          the number of the version
     * @param newerSaveExists whether the branch moved on since the finalized commit
     * @throws NullPointerException     if {@code reference} or {@code commitId} is {@code null}
     * @throws IllegalArgumentException if {@code reference} lies outside {@value StoreReferences#GIT_TAGS},
     *                                  {@code commitId} is no full commit id or {@code number} is less than 1
     */
    public Version {
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(commitId, "commitId");
        if (!reference.startsWith(StoreReferences.GIT_TAGS)) {
            throw new IllegalArgumentException("reference: not a version reference");
        }
        if (!GitIdentity.isFullCommitId(commitId)) {
            throw new IllegalArgumentException("commitId: not a full object id");
        }
        if (number < 1) {
            throw new IllegalArgumentException("number: less than 1");
        }
    }
}
