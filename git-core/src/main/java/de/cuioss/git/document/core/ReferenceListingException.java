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
package de.cuioss.git.document.core;

import java.io.IOException;

/**
 * The loose references of a repository cannot be listed in full ({@link RepositoryReader#references(
 * org.eclipse.jgit.lib.Repository, String)}, GDR-CORE-23): a directory below {@code refs/} cannot be listed, or a
 * loose reference file is there that JGit does not answer as a reference. The message names the rule and the class of
 * the failure only, never a reference, a directory or a path (GDR-NFR-3), and the exception carries no cause, whose
 * message would name one.
 *
 * @since 0.1
 */
public final class ReferenceListingException extends IOException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception.
     *
     * @param message the rule the listing broke, without a reference or a path
     */
    ReferenceListingException(String message) {
        super(message);
    }
}
