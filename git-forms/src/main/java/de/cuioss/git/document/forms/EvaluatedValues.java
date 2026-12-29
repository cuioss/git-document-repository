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
 * The keywords one validation has evaluated on each value of its data, by which {@link MatchBudget} tells the first
 * evaluation of a keyword on a value from every further one (GDR-FORMS-2).
 * <p>
 * A value is told by the data and not by its node, since the validator builds the nodes of a value anew at every place
 * that holds it:
 * <ul>
 * <li>a mapping or a list that is not empty by its identity, so one that data built in memory holds at several places
 * is one value, and a keyword evaluated on it at a second place is evaluated again;</li>
 * <li>every other value, a scalar or an empty mapping or list, by the mapping or list that holds it and its position
 * there: equal scalars are often one object, and so are the empty collections of the JDK, which says nothing about
 * where they lie;</li>
 * <li>a scalar validated alone has no place and is never an evaluation made again.</li>
 * </ul>
 * The record costs one {@code long} for each value a keyword was evaluated on, and a {@link BitSet} beside it only
 * where one of the keywords has a number of {@value Long#SIZE} or more: the evaluators of a schema are numbered in the
 * order of its file, so the keywords of a small schema need none.
 * <p>
 * One instance serves one validation on one thread.
 */
final class EvaluatedValues {

    private final Map<Object, Marks> byContainer = new IdentityHashMap<>();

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
            return byContainer.computeIfAbsent(own, _ -> new Marks()).firstOwn(keyword);
        }
        @Nullable DataNode parent = node.parent();
        @Nullable Object holder = parent == null ? null : container(parent.value());
        return holder == null
                || byContainer.computeIfAbsent(holder, _ -> new Marks()).firstMember(keyword, node.slot(), size(holder));
    }

    /** The value when it is a mapping or a list that is not empty, which its identity tells; {@code null} otherwise. */
    private static @Nullable Object container(@Nullable Object value) {
        return value instanceof Map<?, ?> map && !map.isEmpty() || value instanceof Collection<?> list && !list.isEmpty()
                ? value : null;
    }

    private static int size(Object container) {
        return container instanceof Map<?, ?> map ? map.size() : ((Collection<?>) container).size();
    }

    /** Whether the bit of a keyword was clear in a set that is created when missing; the bit is set. */
    private static boolean firstIn(BitSet beyond, int keyword) {
        boolean first = !beyond.get(keyword - Long.SIZE);
        beyond.set(keyword - Long.SIZE);
        return first;
    }

    /** The keywords evaluated on a mapping or a list and on each of its members that has no identity of its own. */
    private static final class Marks {

        private long own;
        private @Nullable BitSet ownBeyond;
        private long @Nullable [] members;
        private @Nullable BitSet @Nullable [] membersBeyond;

        boolean firstOwn(int keyword) {
            if (keyword < Long.SIZE) {
                long bit = 1L << keyword;
                boolean first = (own & bit) == 0;
                own |= bit;
                return first;
            }
            BitSet beyond = ownBeyond;
            if (beyond == null) {
                beyond = new BitSet();
                ownBeyond = beyond;
            }
            return firstIn(beyond, keyword);
        }

        boolean firstMember(int keyword, int slot, int size) {
            if (keyword < Long.SIZE) {
                long[] marks = members;
                if (marks == null) {
                    marks = new long[size];
                    members = marks;
                }
                long bit = 1L << keyword;
                boolean first = (marks[slot] & bit) == 0;
                marks[slot] |= bit;
                return first;
            }
            @Nullable BitSet[] marks = membersBeyond;
            if (marks == null) {
                marks = new BitSet[size];
                membersBeyond = marks;
            }
            BitSet beyond = marks[slot];
            if (beyond == null) {
                beyond = new BitSet();
                marks[slot] = beyond;
            }
            return firstIn(beyond, keyword);
        }
    }
}
