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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;

/**
 * Reads a {@link Condition} from the value of a key {@code when} of the file of the stages and deadlines of a kind
 * ({@link StageSet}, GDR-FORMS-6), as the YAML reader
 * of the configuration produced it.
 * <p>
 * The forms are {@code {field: <pointer>, equals: <value>}}, {@code {field: <pointer>, in: [<value>, ...]}},
 * {@code {any: [<condition>, ...]}} and {@code {all: [<condition>, ...]}}. A condition is untrusted configuration and is
 * checked against the bounds of {@link Condition} while it is read: at most {@value Condition#MAX_DEPTH} levels of
 * {@code any} and {@code all}, at most {@value Condition#MAX_NODES} nodes and a pointer of at most
 * {@value Condition#MAX_POINTER_LENGTH} characters. Every refusal is the passed-on {@link StoreOutcome#MALFORMED} whose
 * detail names the key path and the rule ({@code deadlines[0].when.field: not a JSON Pointer}), never a value
 * (GDR-NFR-3); the caller prefixes the file. The reader holds no state and may serve every thread.
 */
final class ConditionReader {

    private static final String FIELD = "field";
    private static final String EQUALS = "equals";
    private static final String IN = "in";
    private static final String ANY = "any";
    private static final String ALL = "all";

    private static final Set<String> KEYS = Set.of(FIELD, EQUALS, IN, ANY, ALL);

    private ConditionReader() {
    }

    /**
     * Reads a condition.
     *
     * @param value the value of the key {@code when}
     * @param path  the key path of that value, named in the detail of a refusal
     * @return {@link FormsOutcome#OK} with the condition, or the passed-on {@link StoreOutcome#MALFORMED} whose detail
     *         names the key path and the rule
     * @throws NullPointerException if {@code path} is {@code null}
     */
    static FormsResult<Condition> read(@Nullable Object value, String path) {
        Objects.requireNonNull(path, "path");
        try {
            return FormsResult.ok(new Reading(path).condition(value, path, 0));
        } catch (Refused e) {
            return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, Objects.requireNonNull(e.getMessage())));
        }
    }

    /**
     * Whether a text is a JSON Pointer of RFC 6901 that selects a field: it starts with {@code /}, and every {@code ~}
     * is followed by {@code 0} or {@code 1}.
     *
     * @param text the text
     * @return whether it is such a pointer
     */
    static boolean isPointer(String text) {
        if (text.isEmpty() || text.charAt(0) != '/') {
            return false;
        }
        for (int index = 0; index < text.length(); index++) {
            if (text.charAt(index) == '~') {
                if (index + 1 >= text.length()) {
                    return false;
                }
                char escaped = text.charAt(index + 1);
                if (escaped != '0' && escaped != '1') {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Whether a value is a scalar a condition may compare with: a string, a boolean or a number of the data model, the
     * numbers being exactly those {@link DataNode#canonicalNumber(Object)} gives a canonical form, so a condition
     * literal accepts the numbers document data accepts. {@code null}, a list and a mapping are no such scalar.
     *
     * @param value the value
     * @return whether it is such a scalar
     */
    static boolean isScalar(@Nullable Object value) {
        return value instanceof String || value instanceof Boolean || DataNode.canonicalNumber(value) != null;
    }

    /** One reading of a condition, counting its nodes. */
    private static final class Reading {

        /** The key path of the whole condition, named when it holds too many nodes. */
        private final String root;
        private long nodes;

        Reading(String root) {
            this.root = root;
        }

        private Condition condition(@Nullable Object value, String path, int depth) {
            countNode();
            if (!(value instanceof Map<?, ?> map)) {
                throw new Refused(path + ": not a mapping");
            }
            for (Object key : map.keySet()) {
                if (!(key instanceof String name) || !KEYS.contains(name)) {
                    throw new Refused(path + ": unknown key");
                }
            }
            List<String> forms = List.of(EQUALS, IN, ANY, ALL).stream().filter(map::containsKey).toList();
            if (forms.size() != 1) {
                throw new Refused(path + ": not exactly one of equals, in, any and all");
            }
            String form = forms.getFirst();
            return switch (form) {
                case EQUALS -> new Condition.Equals(field(map, path), scalar(map.get(EQUALS), path + "." + EQUALS));
                case IN -> new Condition.In(field(map, path), values(map.get(IN), path + "." + IN));
                default -> combined(map, form, path, depth);
            };
        }

        private Condition combined(Map<?, ?> map, String form, String path, int depth) {
            if (map.containsKey(FIELD)) {
                throw new Refused(path + "." + FIELD + ": only with equals and in");
            }
            String listPath = path + "." + form;
            if (depth + 1 > Condition.MAX_DEPTH) {
                throw new Refused(listPath + ": nested deeper than " + Condition.MAX_DEPTH + " levels of any and all");
            }
            List<?> items = nonEmptyList(map.get(form), listPath);
            List<Condition> conditions = new ArrayList<>();
            for (int index = 0; index < items.size(); index++) {
                conditions.add(condition(items.get(index), listPath + "[" + index + "]", depth + 1));
            }
            return ANY.equals(form) ? new Condition.Any(conditions) : new Condition.All(conditions);
        }

        private static String field(Map<?, ?> map, String path) {
            String fieldPath = path + "." + FIELD;
            if (!map.containsKey(FIELD)) {
                throw new Refused(fieldPath + ": missing key");
            }
            if (!(map.get(FIELD) instanceof String pointer)) {
                throw new Refused(fieldPath + ": not a string");
            }
            if (pointer.length() > Condition.MAX_POINTER_LENGTH) {
                throw new Refused(fieldPath + ": longer than " + Condition.MAX_POINTER_LENGTH + " characters");
            }
            if (!isPointer(pointer)) {
                throw new Refused(fieldPath + ": not a JSON Pointer");
            }
            return pointer;
        }

        private static Object scalar(@Nullable Object value, String path) {
            if (!isScalar(value)) {
                throw new Refused(path + ": not a scalar");
            }
            return Objects.requireNonNull(value);
        }

        private List<Object> values(@Nullable Object value, String path) {
            List<?> items = nonEmptyList(value, path);
            List<Object> values = new ArrayList<>();
            for (int index = 0; index < items.size(); index++) {
                countNode();
                values.add(scalar(items.get(index), path + "[" + index + "]"));
            }
            return values;
        }

        private static List<?> nonEmptyList(@Nullable Object value, String path) {
            if (!(value instanceof List<?> list)) {
                throw new Refused(path + ": not a list");
            }
            if (list.isEmpty()) {
                throw new Refused(path + ": an empty list");
            }
            return list;
        }

        /**
         * Counts a node and refuses the whole condition at once when it passes the bound, so no oversized list is read
         * to its end.
         */
        private void countNode() {
            nodes++;
            if (nodes > Condition.MAX_NODES) {
                throw new Refused(root + ": more than " + Condition.MAX_NODES + " nodes");
            }
        }
    }

    /** A condition the reader does not accept, carrying the detail: the key path and the rule. */
    private static final class Refused extends RuntimeException {

        private static final long serialVersionUID = 1L;

        Refused(String detail) {
            super(detail, null, false, false);
        }
    }
}
