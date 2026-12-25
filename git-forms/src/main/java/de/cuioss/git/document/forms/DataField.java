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
import java.util.Map;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;

/**
 * How a deadline of a workflow names a field of the data (GDR-FORMS-6), for {@code field} and for {@code met-by}: by the
 * name of a top-level property, or by a JSON Pointer (RFC 6901) into the document joined with its parts, such as
 * {@code /triage/aware-at}, as a condition names its field ({@link Condition}). A name that starts with {@code /} is a
 * pointer; the pointer of a property whose own name starts with it is {@code /~1name}.
 */
final class DataField {

    /** The rule a name breaks that starts with {@code /} and is no JSON Pointer. */
    static final String NOT_A_POINTER = "not a JSON Pointer";

    private static final String POINTER_START = "/";

    private DataField() {
    }

    /**
     * Whether a text names a field: a plain name, or a well-formed pointer.
     *
     * @param name the text
     * @return {@code false} for a text that starts with {@code /} and is no JSON Pointer
     */
    static boolean isField(String name) {
        return !name.startsWith(POINTER_START) || ConditionReader.isPointer(name);
    }

    /**
     * Refuses a name that is no field, for the records of a {@link Deadline}.
     *
     * @param component the component that holds the name
     * @param name      the name
     * @throws IllegalArgumentException if the name starts with {@code /} and is no JSON Pointer; the message holds the
     *                                  component and the rule only
     */
    static void require(String component, String name) {
        if (!isField(name)) {
            throw new IllegalArgumentException(component + ": " + NOT_A_POINTER);
        }
    }

    /**
     * The member names and item positions from the root of the data to a field.
     *
     * @param name the name of the field
     * @return the plain name alone, or the decoded segments of the pointer
     */
    static List<String> path(String name) {
        return name.startsWith(POINTER_START)
                ? Stream.of(name.substring(1).split(POINTER_START, -1)).map(SchemaResources::decodeSegment).toList()
                : List.of(name);
    }

    /**
     * The value of a field.
     *
     * @param data the document joined with its parts
     * @param name the name of the field
     * @return the value, or {@code null} when the data hold none there
     */
    static @Nullable Object value(Map<String, ?> data, String name) {
        return name.startsWith(POINTER_START) ? SchemaResources.pointer(data, name) : data.get(name);
    }
}
