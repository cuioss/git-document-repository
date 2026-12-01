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
package de.cuioss.git.document.directory;

/**
 * The closed list of outcomes of {@code git-directory} (GDR-GEN-3).
 * <p>
 * An operation of {@code git-directory} reports either one of these constants or a non-success outcome of the store it
 * passes on ({@link DirectoryResult.PassedOn}), always in a {@link DirectoryResult}; an expected non-success is never
 * signalled by an exception. Only {@link #OK} is a success. The list carries no domain term.
 *
 * @since 0.1
 */
public enum DirectoryOutcome implements DirectoryResult.Outcome {

    /** Success: the operation completed. */
    OK,

    /** Entry required: raised by the first login when the user has no entry in the person directory (GDR-DIR-3). */
    ENTRY_REQUIRED,

    /**
     * Not bindable: raised by the first login for a bind to an entry that is already bound or that matches none of the
     * entered memberships (GDR-DIR-3).
     */
    NOT_BINDABLE
}
