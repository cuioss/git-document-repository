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
package de.cuioss.git.document.messaging;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A communication type (GDR-MSG-2): an open id of the catalog {@code communication-type}, such as
 * {@code CommunicationType.of("teams")}. A contact of a person names its type by the same id.
 * <p>
 * The constants {@link #INTERNAL} and {@link #EMAIL} name the two types every application has. {@link #INTERNAL} is
 * the application-local channel: it reaches a person by pseudonym and needs no contact.
 * <p>
 * An id is of the form {@code [A-Za-z0-9_-]+}, the form of an id of a catalog, and is compared as written.
 *
 * @param id the id of the type in the catalog
 * @since 0.1
 */
public record CommunicationType(String id) {

    /** The form of an id: letters, digits, underscores and hyphens. */
    public static final Pattern ID_FORM = Pattern.compile("[A-Za-z0-9_-]+");

    /** The type of the application-local channel, with the id {@code internal}. */
    public static final CommunicationType INTERNAL = new CommunicationType("internal");

    /** The type of e-mail, with the id {@code email}. */
    public static final CommunicationType EMAIL = new CommunicationType("email");

    /**
     * Checks the id.
     *
     * @param id the id
     * @throws NullPointerException     if {@code id} is {@code null}
     * @throws IllegalArgumentException if the id is not of the form {@code [A-Za-z0-9_-]+}; the message names the rule,
     *                                  never the id
     */
    public CommunicationType {
        Objects.requireNonNull(id, "id");
        if (!ID_FORM.matcher(id).matches()) {
            throw new IllegalArgumentException("communication type: id: not of the form " + ID_FORM.pattern());
        }
    }

    /**
     * Returns the type of an id.
     *
     * @param id the id of the type in the catalog
     * @return the type
     * @throws NullPointerException     if {@code id} is {@code null}
     * @throws IllegalArgumentException if the id is not of the form {@code [A-Za-z0-9_-]+}
     */
    public static CommunicationType of(String id) {
        return new CommunicationType(id);
    }

    /**
     * Tells whether this is the type of the application-local channel.
     *
     * @return whether this type equals {@link #INTERNAL}
     */
    public boolean isInternal() {
        return INTERNAL.equals(this);
    }
}
