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

import java.util.Arrays;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.Map;


import org.jspecify.annotations.Nullable;

/**
 * The keywords one check has evaluated on each value of its data, by which {@link MatchBudget} tells the first
 * evaluation of a keyword on a value from every further one (GDR-FORMS-2).
 * <p>
 * A value is told by the data and not by its node, since the validator builds the nodes of a value anew at every place
 * that holds it and for every validation of a part of the data:
 * <ul>
 * <li>a mapping or a list that is not empty by its identity, so one that data built in memory holds at several places
 * is one value, and a keyword evaluated on it at a second place is evaluated again;</li>
 * <li>every other value, a scalar or an empty mapping or list, by the mapping or list that holds it and its position
 * there: equal scalars are often one object, and so are the empty collections of the JDK, which says nothing about
 * where they lie;</li>
 * <li>the name of a property, which {@code propertyNames} hands to a schema, by its mapping and the position of the
 * property there, apart from the value of that property;</li>
 * <li>a scalar or an empty mapping or list that is validated alone, which nothing holds, by its validation: that of
 * the document, or that of a part of it ({@link #apart()}).</li>
 * </ul>
 * The evaluators are numbered in the order the validator makes them ({@link CountedEvaluations}): those of a schema
 * object, then those of its sub-schemas, before its next keyword. The keywords evaluated on one value therefore lie in
 * a few runs of numbers, far from each other: those of a schema object, those of the target of its reference. So the
 * record keeps for a value one {@code long} for each run of {@value #RUN} numbers that holds a keyword evaluated on
 * it, with the number of the run: the first one beside the value, each further one in a sorted list. Its size grows
 * with the values and with the evaluations made for the first time, at most one {@code long} and one {@code int} for
 * each, and never with the number of a keyword or the distance between two.
 * <p>
 * One instance serves one check on one thread.
 */
final class EvaluatedValues {

    /** The numbers of keywords one {@code long} stands for. */
    private static final int RUN = Long.SIZE;

    private final Map<Object, Marks> byContainer = new IdentityHashMap<>();

    /** The keywords evaluated on a scalar or an empty value that is validated alone. */
    private Marks alone = new Marks();

    /**
     * Records that a keyword is evaluated on a value.
     *
     * @param keyword the number of the evaluator, from 0
     * @param node    the node of the value
     * @return whether this is the first evaluation of the keyword on the value
     */
    boolean first(int keyword, DataNode node) {
        @Nullable Object own = container(node.value());
        if (own != null) {
            return marks(own).first(keyword);
        }
        @Nullable DataNode parent = node.parent();
        @Nullable Object holder = parent == null ? null : container(parent.value());
        return holder == null ? alone.first(keyword) : marks(holder).members(size(holder)).first(node.slot(), keyword);
    }

    /**
     * Records that a keyword is evaluated on the name of a property.
     *
     * @param keyword the number of the evaluator, from 0
     * @param object  the node of the mapping that holds the property
     * @param slot    the position of the property in the mapping, from 0
     * @return whether this is the first evaluation of the keyword on the name; {@code false} for a position the
     *         mapping does not have, of which nothing is known
     */
    boolean firstName(int keyword, DataNode object, int slot) {
        @Nullable Object holder = container(object.value());
        return holder != null && slot >= 0 && slot < size(holder)
                && marks(holder).names(size(holder)).first(slot, keyword);
    }

    /**
     * Starts the validation of a part of the data apart: a scalar or an empty value validated alone is a value of
     * that validation.
     *
     * @return what was recorded for the validation around it, for {@link #resume(Marks)}
     */
    Marks apart() {
        Marks around = alone;
        alone = new Marks();
        return around;
    }

    /**
     * Ends a validation apart.
     *
     * @param around what {@link #apart()} returned
     */
    void resume(Marks around) {
        alone = around;
    }

    private Marks marks(Object container) {
        return byContainer.computeIfAbsent(container, _ -> new Marks());
    }

    /**
     * The value when it is a mapping or a list that is not empty, which its identity tells.
     *
     * @param value a value of the data model
     * @return the value, or {@code null} for a scalar and for an empty mapping or list
     */
    static @Nullable Object container(@Nullable Object value) {
        boolean mapping = value instanceof Map<?, ?> map && !map.isEmpty();
        boolean list = value instanceof Collection<?> items && !items.isEmpty();
        return (mapping || list) ? value : null;
    }

    private static int size(Object container) {
        return container instanceof Map<?, ?> map ? map.size() : ((Collection<?>) container).size();
    }

    /**
     * The keywords evaluated on a mapping or a list, on each of its members that has no identity of its own and on
     * the names of its properties.
     */
    static final class Marks {

        /** The run of the first keyword evaluated and one more, so that 0 says none. */
        private int run;
        private long bits;
        private @Nullable Runs further;
        private @Nullable Slots members;
        private @Nullable Slots names;

        private Marks() {
        }

        private boolean first(int keyword) {
            int of = keyword / RUN + 1;
            if (run == 0) {
                run = of;
            }
            if (run != of) {
                @Nullable Runs kept = further;
                if (kept == null) {
                    kept = new Runs();
                    further = kept;
                }
                return kept.first(keyword);
            }
            long bit = 1L << keyword % RUN;
            boolean first = (bits & bit) == 0;
            bits |= bit;
            return first;
        }

        private Slots members(int size) {
            @Nullable Slots kept = members;
            if (kept == null) {
                kept = new Slots(size);
                members = kept;
            }
            return kept;
        }

        private Slots names(int size) {
            @Nullable Slots kept = names;
            if (kept == null) {
                kept = new Slots(size);
                names = kept;
            }
            return kept;
        }
    }

    /** The keywords evaluated on each position of a mapping or a list. */
    private static final class Slots {

        /** For each position the run of the first keyword evaluated there and one more, so that 0 says none. */
        private final int[] run;
        private final long[] bits;
        private @Nullable Runs @Nullable [] further;

        Slots(int size) {
            run = new int[size];
            bits = new long[size];
        }

        /**
         * @return whether the keyword is evaluated for the first time at the position; {@code false} for a position
         *         beyond those the mapping or list had when its first keyword was evaluated, of which nothing is known
         */
        boolean first(int slot, int keyword) {
            if (slot >= run.length) {
                return false;
            }
            int of = keyword / RUN + 1;
            if (run[slot] == 0) {
                run[slot] = of;
            }
            if (run[slot] != of) {
                return further(slot).first(keyword);
            }
            long bit = 1L << keyword % RUN;
            boolean first = (bits[slot] & bit) == 0;
            bits[slot] |= bit;
            return first;
        }

        private Runs further(int slot) {
            @Nullable Runs @Nullable [] all = further;
            if (all == null) {
                all = new Runs[run.length];
                further = all;
            }
            @Nullable Runs kept = all[slot];
            if (kept == null) {
                kept = new Runs();
                all[slot] = kept;
            }
            return kept;
        }
    }

    /** The keywords evaluated on a value outside the run of the first one: the runs in ascending order. */
    private static final class Runs {

        private int[] run = new int[2];
        private long[] bits = new long[2];
        private int count;

        boolean first(int keyword) {
            int of = keyword / RUN;
            int at = Arrays.binarySearch(run, 0, count, of);
            if (at < 0) {
                at = -at - 1;
                if (count == run.length) {
                    run = Arrays.copyOf(run, count * 2);
                    bits = Arrays.copyOf(bits, count * 2);
                }
                System.arraycopy(run, at, run, at + 1, count - at);
                System.arraycopy(bits, at, bits, at + 1, count - at);
                run[at] = of;
                bits[at] = 0;
                count++;
            }
            long bit = 1L << keyword % RUN;
            boolean first = (bits[at] & bit) == 0;
            bits[at] |= bit;
            return first;
        }
    }
}
