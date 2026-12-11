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

/**
 * One trailer of an {@link Attestation}: a key and a value, written as the line {@code <key>: <value>} into a save or
 * version commit (GDR-STORE-13).
 * <p>
 * The record checks only that both are present. Their syntax is checked by the store on every save and finalize, so an
 * attestation of the application's own type cannot bypass it (see {@link Attestation#of(Trailer...)}).
 *
 * @param key   the key of the trailer
 * @param value the value of the trailer
 * @since 0.1
 */
public record Trailer(String key, String value) {

    /**
     * Checks that key and value are present.
     *
     * @param key   the key
     * @param value the value
     * @throws NullPointerException if {@code key} or {@code value} is {@code null}
     */
    public Trailer {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(value, "value");
    }

    /**
     * Renders the trailer without its value (GDR-NFR-3): what an application attests may be personal data.
     *
     * @return the rendering, naming the key only
     */
    @Override
    public String toString() {
        return "Trailer[key=" + key + "]";
    }
}
