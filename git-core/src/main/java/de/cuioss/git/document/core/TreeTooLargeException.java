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
 * A tree holds more entries or more levels than a read of the libraries takes ({@link TreeBound}, GDR-CORE-9), or a
 * notes tree more notes than {@link GitNotes#MAX_NOTES}. The message names the bound only, never a path or an id
 * (GDR-NFR-3).
 *
 * @since 0.1
 */
public final class TreeTooLargeException extends IOException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception.
     *
     * @param message the bound the tree exceeds, without a path
     */
    TreeTooLargeException(String message) {
        super(message);
    }
}
