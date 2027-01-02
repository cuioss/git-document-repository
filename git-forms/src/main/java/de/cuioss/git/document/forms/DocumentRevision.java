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

import java.util.Objects;

/**
 * What a document or entry holds at one commit (GDR-FORMS-19): the revision a reviewer names with a verdict or a
 * finalize, and the commit it was read from. Two commits that hold the same content have the same revision: a commit
 * that changes only what the library writes itself, such as the status or the completion of a stage, changes none.
 *
 * @param revision the digest of the content, 64 hexadecimal digits in lower case; it names no data
 * @param commitId the full id of the commit, the tip of the branch of the document or entry when it was read
 * @since 0.1
 */
public record DocumentRevision(String revision, String commitId) {

    /**
     * Checks the components.
     *
     * @param revision the digest of the content
     * @param commitId the full id of the commit
     * @throws NullPointerException if a component is {@code null}
     */
    public DocumentRevision {
        Objects.requireNonNull(revision, "revision");
        Objects.requireNonNull(commitId, "commitId");
    }
}
