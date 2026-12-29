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

import java.util.BitSet;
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
 * The evaluators are numbered in the order the validator makes them ({@link CountedEvaluations}), so those of one
 * schema object follow each other, and a value is mostly looked at by the keywords of few schema objects. The record
 * therefore keeps for each value the number of the first keyword evaluated on it and one {@code long}, whose bits
 * stand for the {@value #NEAR} numbers from that one on, and for a keyword outside them one bit for each number
 * between it and the first one. Its size grows with the values, and for a value with the distance between the
 * numbers of the keywords evaluated on it, never with the number of a keyword itself.
 * <p>
 * One instance serves one check on one thread.
 */
final class EvaluatedValues {

    /** The numbers of keywords the {@code long} of a value stands for. */
    private static final int NEAR = Long.SIZE;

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

        private int from = -1;
        private long near;
        private @Nullable Far far;
        private @Nullable Slots members;
        private @Nullable Slots names;

        private Marks() {
        }

        private boolean first(int keyword) {
            if (from < 0) {
                from = keyword;
            }
            int distance = keyword - from;
            if (distance < 0 || distance >= NEAR) {
                @Nullable Far kept = far;
                if (kept == null) {
                    kept = new Far();
                    far = kept;
                }
                return kept.first(distance);
            }
            boolean first = (near & 1L << distance) == 0;
            near |= 1L << distance;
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

        /** For each position the number of the first keyword evaluated there and one more, so that 0 says none. */
        private final int[] from;
        private final long[] near;
        private Far @Nullable [] far;

        Slots(int size) {
            from = new int[size];
            near = new long[size];
        }

        boolean first(int slot, int keyword) {
            if (from[slot] == 0) {
                from[slot] = keyword + 1;
            }
            int distance = keyword - from[slot] + 1;
            if (distance < 0 || distance >= NEAR) {
                Far @Nullable [] all = far;
                if (all == null) {
                    all = new Far[from.length];
                    far = all;
                }
                @Nullable Far kept = all[slot];
                if (kept == null) {
                    kept = new Far();
                    all[slot] = kept;
                }
                return kept.first(distance);
            }
            boolean first = (near[slot] & 1L << distance) == 0;
            near[slot] |= 1L << distance;
            return first;
        }
    }

    /** The keywords evaluated on a value whose numbers lie outside the {@value #NEAR} from the first one on. */
    private static final class Far {

        private @Nullable BitSet above;
        private @Nullable BitSet below;

        /**
         * @param distance the number of the keyword less that of the first one: negative, or {@value #NEAR} and more
         */
        boolean first(int distance) {
            if (distance < 0) {
                @Nullable BitSet kept = below;
                if (kept == null) {
                    kept = new BitSet();
                    below = kept;
                }
                return firstIn(kept, -distance - 1);
            }
            @Nullable BitSet kept = above;
            if (kept == null) {
                kept = new BitSet();
                above = kept;
            }
            return firstIn(kept, distance - NEAR);
        }

        private static boolean firstIn(BitSet bits, int bit) {
            boolean first = !bits.get(bit);
            bits.set(bit);
            return first;
        }
    }
}
