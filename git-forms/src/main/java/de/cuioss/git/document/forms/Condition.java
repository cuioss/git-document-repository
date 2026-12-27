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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;


import org.jspecify.annotations.Nullable;

/**
 * A condition on the data of a document (GDR-FORMS-6): the one condition language of {@code git-forms}, used by the key
 * {@code when} of a deadline and of a stage (GDR-FORMS-5).
 * <p>
 * A field condition names a field by a JSON Pointer (RFC 6901) from the root of the data of the document joined with
 * its parts, so {@code /triage/relevant} reaches the field {@code relevant} of the split part {@code triage}; an array
 * index selects an item only in the canonical form of RFC 6901, section 4. {@link Equals} holds when the pointer selects
 * a value equal to its value, {@link In} when it selects a value equal to one of its values; a pointer that selects
 * nothing, or a value of another type, never holds and is no error. Strings compare by their characters, booleans by
 * value and numbers by value whatever their notation ({@code 10}, {@code 1e1} and {@code 10.0} are equal), as the data
 * model compares them. {@link Any} holds when one of its conditions holds, {@link All} when every one does.
 * <p>
 * A condition is bounded: at most {@value #MAX_DEPTH} nested levels of {@link Any} and {@link All}, at most
 * {@value #MAX_NODES} nodes (every condition and every value of an {@link In} counting one), and a pointer of at most
 * {@value #MAX_POINTER_LENGTH} characters. The workflow reads a condition from its file and refuses one beyond a bound
 * as a result; a condition built in memory beyond a bound is a programming error, refused by its constructor. So
 * {@link #holds(Map)} recurses at most {@value #MAX_DEPTH} levels and never throws for data of the data model. A
 * condition is immutable and may serve every thread.
 *
 * @since 0.1
 */
public sealed interface Condition permits Condition.Equals, Condition.In, Condition.Any, Condition.All {

    /** The most nested levels of {@link Any} and {@link All} a condition may hold; a field condition has none. */
    int MAX_DEPTH = 16;

    /** The most nodes a condition may hold, every condition and every value of an {@link In} counting one. */
    int MAX_NODES = 256;

    /** The most characters the JSON Pointer of a field condition may have. */
    int MAX_POINTER_LENGTH = 1024;

    /**
     * Evaluates the condition on data.
     *
     * @param data the data of the document joined with its parts
     * @return whether the condition holds for the data; {@code false} for a field the data do not hold or hold with a
     *         value of another type
     * @throws NullPointerException if {@code data} is {@code null}
     */
    boolean holds(Map<String, ?> data);

    /**
     * The levels of {@link Any} and {@link All} of the condition, {@code 0} for a field condition.
     *
     * @return the depth
     */
    int depth();

    /**
     * The nodes of the condition: every condition and every value of an {@link In} counting one.
     *
     * @return the number of nodes
     */
    int nodes();

    /**
     * A field equals a value: the form {@code {field: <pointer>, equals: <value>}}.
     *
     * @param pointer the JSON Pointer of the field from the root of the data joined with its parts
     * @param value   the value, a string, a number or a boolean of the data model
     * @since 0.1
     */
    record Equals(String pointer, Object value) implements Condition {

        /**
         * Checks the components.
         *
         * @param pointer the pointer
         * @param value   the value
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the pointer is no JSON Pointer or longer than {@value #MAX_POINTER_LENGTH}
         *                                  characters, or the value is no scalar of the data model
         */
        public Equals {
            requirePointer(pointer);
            requireScalar(value);
        }

        @Override
        public boolean holds(Map<String, ?> data) {
            Objects.requireNonNull(data, "data");
            return scalarEquals(value, select(data, pointer));
        }

        @Override
        public int depth() {
            return 0;
        }

        @Override
        public int nodes() {
            return 1;
        }

        /**
         * Renders the pointer only, never the value (GDR-NFR-3).
         *
         * @return the rendering
         */
        @Override
        public String toString() {
            return "Equals[pointer=" + pointer + "]";
        }
    }

    /**
     * A field equals one of several values: the form {@code {field: <pointer>, in: [<value>, ...]}}.
     *
     * @param pointer the JSON Pointer of the field from the root of the data joined with its parts
     * @param values  the values, a non-empty list of strings, numbers or booleans of the data model
     * @since 0.1
     */
    record In(String pointer, List<Object> values) implements Condition {

        /**
         * Checks and copies the components.
         *
         * @param pointer the pointer
         * @param values  the values
         * @throws NullPointerException     if a component or a value is {@code null}
         * @throws IllegalArgumentException if the pointer is no JSON Pointer or longer than {@value #MAX_POINTER_LENGTH}
         *                                  characters, the list is empty, a value is no scalar of the data model, or
         *                                  the condition holds more than {@value #MAX_NODES} nodes
         */
        public In {
            requirePointer(pointer);
            values = List.copyOf(Objects.requireNonNull(values, "values"));
            if (values.isEmpty()) {
                throw new IllegalArgumentException("in: an empty list");
            }
            values.forEach(Condition::requireScalar);
            if (1L + values.size() > MAX_NODES) {
                throw new IllegalArgumentException("in: more than " + MAX_NODES + " nodes");
            }
        }

        @Override
        public boolean holds(Map<String, ?> data) {
            Objects.requireNonNull(data, "data");
            @Nullable Object selected = select(data, pointer);
            return values.stream().anyMatch(candidate -> scalarEquals(candidate, selected));
        }

        @Override
        public int depth() {
            return 0;
        }

        @Override
        public int nodes() {
            return 1 + values.size();
        }

        /**
         * Renders the pointer and the number of values only, never a value (GDR-NFR-3).
         *
         * @return the rendering
         */
        @Override
        public String toString() {
            return "In[pointer=" + pointer + ", values=" + values.size() + "]";
        }
    }

    /**
     * One of several conditions holds: the form {@code {any: [<condition>, ...]}}.
     *
     * @param conditions the conditions, a non-empty list
     * @since 0.1
     */
    record Any(List<Condition> conditions) implements Condition {

        /**
         * Checks and copies the conditions.
         *
         * @param conditions the conditions
         * @throws NullPointerException     if the list or a condition is {@code null}
         * @throws IllegalArgumentException if the list is empty, or the condition would be nested deeper than
         *                                  {@value #MAX_DEPTH} levels or hold more than {@value #MAX_NODES} nodes
         */
        public Any {
            conditions = requireConditions(conditions, "any");
        }

        @Override
        public boolean holds(Map<String, ?> data) {
            Objects.requireNonNull(data, "data");
            for (Condition condition : conditions) {
                if (condition.holds(data)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public int depth() {
            return 1 + conditions.stream().mapToInt(Condition::depth).max().orElse(0);
        }

        @Override
        public int nodes() {
            return 1 + conditions.stream().mapToInt(Condition::nodes).sum();
        }
    }

    /**
     * Every one of several conditions holds: the form {@code {all: [<condition>, ...]}}.
     *
     * @param conditions the conditions, a non-empty list
     * @since 0.1
     */
    record All(List<Condition> conditions) implements Condition {

        /**
         * Checks and copies the conditions.
         *
         * @param conditions the conditions
         * @throws NullPointerException     if the list or a condition is {@code null}
         * @throws IllegalArgumentException if the list is empty, or the condition would be nested deeper than
         *                                  {@value #MAX_DEPTH} levels or hold more than {@value #MAX_NODES} nodes
         */
        public All {
            conditions = requireConditions(conditions, "all");
        }

        @Override
        public boolean holds(Map<String, ?> data) {
            Objects.requireNonNull(data, "data");
            for (Condition condition : conditions) {
                if (!condition.holds(data)) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public int depth() {
            return 1 + conditions.stream().mapToInt(Condition::depth).max().orElse(0);
        }

        @Override
        public int nodes() {
            return 1 + conditions.stream().mapToInt(Condition::nodes).sum();
        }
    }

    /**
     * Whether a condition can hold when only some fields can hold a value. A field condition cannot hold on a field
     * that holds none, an {@link Any} can hold when one of its conditions can, an {@link All} when every one can.
     *
     * @param condition the condition
     * @param reachable whether the field of a JSON Pointer can hold a value
     * @return {@code false} exactly when the condition holds for no data
     */
    static boolean canHold(Condition condition, Predicate<String> reachable) {
        return switch (condition) {
            case Equals(String pointer, _) -> reachable.test(pointer);
            case In(String pointer, _) -> reachable.test(pointer);
            case Any(List<Condition> conditions) ->
                conditions.stream().anyMatch(alternative -> canHold(alternative, reachable));
            case All(List<Condition> conditions) ->
                conditions.stream().allMatch(required -> canHold(required, reachable));
        };
    }

    private static void requirePointer(String pointer) {
        Objects.requireNonNull(pointer, "pointer");
        if (pointer.length() > MAX_POINTER_LENGTH) {
            throw new IllegalArgumentException("field: longer than " + MAX_POINTER_LENGTH + " characters");
        }
        if (!ConditionReader.isPointer(pointer)) {
            throw new IllegalArgumentException("field: not a JSON Pointer");
        }
    }

    private static void requireScalar(Object value) {
        Objects.requireNonNull(value, "value");
        if (!ConditionReader.isScalar(value)) {
            throw new IllegalArgumentException("value: not a scalar of the data model");
        }
    }

    private static List<Condition> requireConditions(List<Condition> conditions, String form) {
        List<Condition> copy = List.copyOf(Objects.requireNonNull(conditions, "conditions"));
        if (copy.isEmpty()) {
            throw new IllegalArgumentException(form + ": an empty list");
        }
        if (1 + copy.stream().mapToInt(Condition::depth).max().orElse(0) > MAX_DEPTH) {
            throw new IllegalArgumentException(form + ": nested deeper than " + MAX_DEPTH + " levels of any and all");
        }
        long nodes = 1;
        for (Condition condition : copy) {
            nodes += condition.nodes();
        }
        if (nodes > MAX_NODES) {
            throw new IllegalArgumentException(form + ": more than " + MAX_NODES + " nodes");
        }
        return copy;
    }

    /**
     * Whether a value of the data equals a scalar of a condition: strings by their characters, booleans by value,
     * numbers by their canonical form; a value of another type, or one outside the data model, is never equal.
     */
    private static boolean scalarEquals(Object expected, @Nullable Object actual) {
        if (expected instanceof String || expected instanceof Boolean) {
            return expected.equals(actual);
        }
        BigDecimal number = DataNode.canonicalNumber(actual);
        BigDecimal wanted = DataNode.canonicalNumber(expected);
        return number != null && wanted != null && number.compareTo(wanted) == 0;
    }

    /**
     * The value a pointer selects in the data, read token by token without recursion; {@code null} when it selects
     * nothing or selects {@code null}, which no scalar of a condition equals.
     */
    private static @Nullable Object select(Map<String, ?> data, String pointer) {
        @Nullable Object current = data;
        for (String token : tokens(pointer)) {
            switch (current) {
                case Map<?, ?> map -> current = map.get(token);
                case List<?> list -> {
                    int index = index(token);
                    current = index < 0 || index >= list.size() ? null : list.get(index);
                }
                case null, default -> {
                    return null;
                }
            }
        }
        return current;
    }

    /** The decoded reference tokens of a pointer: {@code ~1} is {@code /}, {@code ~0} is {@code ~}. */
    static List<String> tokens(String pointer) {
        List<String> tokens = new ArrayList<>();
        int start = 1;
        while (start <= pointer.length()) {
            int end = pointer.indexOf('/', start);
            if (end < 0) {
                end = pointer.length();
            }
            tokens.add(pointer.substring(start, end).replace("~1", "/").replace("~0", "~"));
            start = end + 1;
        }
        return tokens;
    }

    /**
     * The index a token names in the canonical form of RFC 6901, section 4 ({@code 0}, or a digit from 1 to 9 followed
     * by digits), or {@code -1} for any other token and for an index beyond the range of {@code int}.
     */
    private static int index(String token) {
        if (token.isEmpty() || token.length() > 10 || (token.length() > 1 && token.charAt(0) == '0')) {
            return -1;
        }
        long index = 0;
        for (int position = 0; position < token.length(); position++) {
            char digit = token.charAt(position);
            if (digit < '0' || digit > '9') {
                return -1;
            }
            index = index * 10 + (digit - '0');
        }
        return index > Integer.MAX_VALUE ? -1 : (int) index;
    }
}
