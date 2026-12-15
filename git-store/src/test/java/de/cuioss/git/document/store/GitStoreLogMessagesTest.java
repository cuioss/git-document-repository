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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;


import de.cuioss.tools.logging.LogRecord;
import de.cuioss.tools.logging.LogRecordModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Checks the {@link LogRecord} holder of {@code git-store} in code (GDR-GEN-4), as {@code GitCoreLogMessagesTest} checks
 * that of {@code git-core}: every identifier is unique, lies within the range of its level class, and every record
 * carries the prefix {@value GitStoreLogMessages#PREFIX}. The records are collected by reflection over the nested level
 * classes, so a level class or record added later is checked too. The test reads no document.
 */
@DisplayName("GitStoreLogMessages (GDR-GEN-4)")
class GitStoreLogMessagesTest {

    /** The CUI identifier range of each level, inclusive. */
    private static final Map<String, int[]> RANGES = Map.of("INFO", new int[]{1, 99}, "WARN", new int[]{100, 199},
            "ERROR", new int[]{200, 299}, "FATAL", new int[]{300, 399});

    /** One record found in a level class. */
    private record Found(String level, String name, LogRecord value) {
    }

    @Test
    @DisplayName("GDR-GEN-4: every identifier is unique, within its level's range, and carries the prefix GIT_STORE")
    void holderIsConsistent() {
        var found = records(GitStoreLogMessages.class);

        var violations = violations(GitStoreLogMessages.class, found, GitStoreLogMessages.PREFIX);

        assertAll(
                () -> assertFalse(found.isEmpty(), "the holder carries records"),
                () -> assertTrue(found.stream().map(Found::level).anyMatch("INFO"::equals),
                        "the level class INFO is collected"),
                () -> assertTrue(found.stream().map(Found::level).anyMatch("WARN"::equals),
                        "the level class WARN is collected"),
                () -> assertEquals(List.of(), violations, "no identifier violates the holder rules"));
    }

    @Test
    @DisplayName("GDR-STORE-26: the hold of a branch is a WARN and its release an INFO, each naming the alias and commits")
    void holdMessages() {
        var alias = "alias";
        var held = "1111111111111111111111111111111111111111";
        var offending = "2222222222222222222222222222222222222222";

        var warned = GitStoreLogMessages.WARN.BRANCH_HELD.format(alias, held, offending);
        var released = GitStoreLogMessages.INFO.HOLD_RELEASED.format(alias, offending, held);

        assertAll(
                () -> assertEquals("GIT_STORE-115", GitStoreLogMessages.WARN.BRANCH_HELD.resolveIdentifierString(),
                        "the WARN identifier"),
                () -> assertEquals("GIT_STORE-11", GitStoreLogMessages.INFO.HOLD_RELEASED.resolveIdentifierString(),
                        "the INFO identifier"),
                () -> assertTrue(warned.contains(alias) && warned.contains(held) && warned.contains(offending),
                        "the hold names the alias and both commits"),
                () -> assertTrue(released.contains(alias) && released.contains(held) && released.contains(offending),
                        "the release names the alias and both commits"));
    }

    @Test
    @DisplayName("GDR-GEN-4: a duplicate, an out-of-range identifier, a foreign prefix and an unknown level are reported")
    void violationsAreReported() {
        var found = records(BrokenHolder.class);

        var violations = violations(BrokenHolder.class, found, GitStoreLogMessages.PREFIX);

        assertAll(
                () -> assertEquals(Set.of(
                                "BrokenHolder.ERROR.DUPLICATE: identifier 200 is also used by another record",
                                "BrokenHolder.ERROR.FIRST: identifier 200 is also used by another record",
                                "BrokenHolder.ERROR.OUT_OF_RANGE: identifier 150 lies outside ERROR 200-299",
                                "BrokenHolder.ERROR.FOREIGN: prefix OTHER instead of GIT_STORE",
                                "BrokenHolder.NOTICE: NOTICE is no level"),
                        Set.copyOf(violations), "each broken rule is reported for its record or level class"),
                () -> assertEquals(5, violations.size(), "each violation is reported once"));
    }

    @Test
    @DisplayName("GDR-GEN-4: the end of a schedule is GIT_STORE-116 and names the schedule and the alias only")
    void scheduleEndedNamesScheduleAndAlias() {
        var message = GitStoreLogMessages.WARN.SCHEDULE_ENDED;

        assertAll(
                () -> assertEquals("GIT_STORE-116", message.resolveIdentifierString(), "the identifier"),
                () -> assertEquals("GIT_STORE-116: The fetch schedule of repository main-docs ended without completing",
                        message.format(CloneSchedules.FETCH_SCHEDULE, "main-docs"), "the fetch schedule"),
                () -> assertEquals(
                        "GIT_STORE-116: The anchoring schedule of repository main-docs ended without completing",
                        message.format(CloneSchedules.ANCHORING, "main-docs"), "the anchoring schedule"));
    }

    /**
     * Collects every static {@link LogRecord} field of every nested class of a holder. A nested class named after no
     * level is reported as a violation by {@link #violations(Class, List, String)} whether or not it holds a record.
     */
    private static List<Found> records(Class<?> holder) {
        var found = new ArrayList<Found>();
        for (Class<?> level : holder.getDeclaredClasses()) {
            for (Field field : level.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) && LogRecord.class.isAssignableFrom(field.getType())) {
                    String name = holder.getSimpleName() + "." + level.getSimpleName() + "." + field.getName();
                    found.add(new Found(level.getSimpleName(), name, read(field)));
                }
            }
        }
        return found;
    }

    private static LogRecord read(Field field) {
        try {
            field.setAccessible(true);
            return (LogRecord) field.get(null);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("cannot read " + field, e);
        }
    }

    /**
     * Every broken rule: one line per nested class of the holder named after no level, checked whatever the class
     * holds, so an empty class is reported too, and one line per rule and record.
     */
    private static List<String> violations(Class<?> holder, List<Found> found, String prefix) {
        var violations = new ArrayList<String>();
        for (Class<?> level : holder.getDeclaredClasses()) {
            if (!RANGES.containsKey(level.getSimpleName())) {
                violations.add(holder.getSimpleName() + "." + level.getSimpleName() + ": " + level.getSimpleName()
                        + " is no level");
            }
        }
        Map<Integer, Integer> uses = new HashMap<>();
        found.forEach(entry -> uses.merge(entry.value().getIdentifier(), 1, Integer::sum));
        for (Found entry : found) {
            int identifier = entry.value().getIdentifier();
            int[] range = RANGES.get(entry.level());
            if (range != null && (identifier < range[0] || identifier > range[1])) {
                violations.add(entry.name() + ": identifier " + identifier + " lies outside " + entry.level() + " "
                        + range[0] + "-" + range[1]);
            }
            if (uses.get(identifier) > 1) {
                violations.add(entry.name() + ": identifier " + identifier + " is also used by another record");
            }
            if (!prefix.equals(entry.value().getPrefix())) {
                violations.add(entry.name() + ": prefix " + entry.value().getPrefix() + " instead of " + prefix);
            }
        }
        return violations;
    }

    /** A holder that breaks each rule once, to show that the checks fail for it. */
    static final class BrokenHolder {

        static final class ERROR {

            static final LogRecord DUPLICATE = logRecord(GitStoreLogMessages.PREFIX, 200);
            static final LogRecord OUT_OF_RANGE = logRecord(GitStoreLogMessages.PREFIX, 150);
            static final LogRecord FOREIGN = logRecord("OTHER", 201);
            static final LogRecord FIRST = logRecord(GitStoreLogMessages.PREFIX, 200);

            private ERROR() {
            }
        }

        /** A level class named after no level that holds no record: only the check of the class name can report it. */
        static final class NOTICE {

            private NOTICE() {
            }
        }

        private BrokenHolder() {
        }

        private static LogRecord logRecord(String prefix, int identifier) {
            return LogRecordModel.builder().template("broken").prefix(prefix).identifier(identifier).build();
        }
    }
}
