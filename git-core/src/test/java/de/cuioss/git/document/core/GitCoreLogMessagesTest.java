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
 * Checks the {@link LogRecord} holder of {@code git-core} in code (GDR-GEN-4): every identifier is unique, lies within
 * the range of its level class, and every record carries the prefix {@value GitCoreLogMessages#PREFIX}. The records are
 * collected by reflection over the nested level classes, so a level class or record added later is checked too. The
 * test reads no document.
 */
@DisplayName("GitCoreLogMessages (GDR-GEN-4)")
class GitCoreLogMessagesTest {

    /** The CUI identifier range of each level, inclusive. */
    private static final Map<String, int[]> RANGES = Map.of("INFO", new int[]{1, 99}, "WARN", new int[]{100, 199},
            "ERROR", new int[]{200, 299}, "FATAL", new int[]{300, 399});

    /** One record found in a level class. */
    private record Found(String level, String name, LogRecord value) {
    }

    @Test
    @DisplayName("GDR-GEN-4: every identifier is unique, within its level's range, and carries the prefix GIT_CORE")
    void holderIsConsistent() {
        var found = records(GitCoreLogMessages.class);

        var violations = violations(found, GitCoreLogMessages.PREFIX);

        assertAll(
                () -> assertFalse(found.isEmpty(), "the holder carries records"),
                () -> assertTrue(found.stream().map(Found::level).anyMatch("INFO"::equals),
                        "the level class INFO is collected"),
                () -> assertTrue(found.stream().map(Found::level).anyMatch("WARN"::equals),
                        "the level class WARN is collected"),
                () -> assertEquals(List.of(), violations, "no identifier violates the holder rules"));
    }

    @Test
    @DisplayName("GDR-GEN-4: a duplicate, an out-of-range identifier, a foreign prefix and an unknown level are reported")
    void violationsAreReported() {
        var found = records(BrokenHolder.class);

        var violations = violations(found, GitCoreLogMessages.PREFIX);

        assertAll(
                () -> assertEquals(Set.of(
                                "BrokenHolder.WARN.DUPLICATE: identifier 100 is also used by another record",
                                "BrokenHolder.WARN.FIRST: identifier 100 is also used by another record",
                                "BrokenHolder.WARN.OUT_OF_RANGE: identifier 5 lies outside WARN 100-199",
                                "BrokenHolder.WARN.FOREIGN: prefix OTHER instead of GIT_CORE",
                                "BrokenHolder.NOTICE.UNKNOWN_LEVEL: NOTICE is no level"),
                        Set.copyOf(violations), "each broken rule is reported for its record"),
                () -> assertEquals(5, violations.size(), "each violation is reported once"));
    }

    /**
     * Collects every static {@link LogRecord} field of every nested class of a holder. A nested class named after no
     * level is reported as a violation by {@link #violations(List, String)} through the level {@code ?}.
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

    /** Every broken rule of the records, one line per rule and record. */
    private static List<String> violations(List<Found> found, String prefix) {
        Map<Integer, Integer> uses = new HashMap<>();
        found.forEach(record -> uses.merge(record.value().getIdentifier(), 1, Integer::sum));
        var violations = new ArrayList<String>();
        for (Found record : found) {
            int identifier = record.value().getIdentifier();
            int[] range = RANGES.get(record.level());
            if (range == null) {
                violations.add(record.name() + ": " + record.level() + " is no level");
            } else if (identifier < range[0] || identifier > range[1]) {
                violations.add(record.name() + ": identifier " + identifier + " lies outside " + record.level() + " "
                        + range[0] + "-" + range[1]);
            }
            if (uses.get(identifier) > 1) {
                violations.add(record.name() + ": identifier " + identifier + " is also used by another record");
            }
            if (!prefix.equals(record.value().getPrefix())) {
                violations.add(record.name() + ": prefix " + record.value().getPrefix() + " instead of " + prefix);
            }
        }
        return violations;
    }

    /** A holder that breaks each rule once, to show that the checks fail for it. */
    static final class BrokenHolder {

        static final class WARN {

            static final LogRecord DUPLICATE = record(GitCoreLogMessages.PREFIX, 100);
            static final LogRecord OUT_OF_RANGE = record(GitCoreLogMessages.PREFIX, 5);
            static final LogRecord FOREIGN = record("OTHER", 101);
            static final LogRecord FIRST = record(GitCoreLogMessages.PREFIX, 100);

            private WARN() {
            }
        }

        static final class NOTICE {

            static final LogRecord UNKNOWN_LEVEL = record(GitCoreLogMessages.PREFIX, 1);

            private NOTICE() {
            }
        }

        private BrokenHolder() {
        }

        private static LogRecord record(String prefix, int identifier) {
            return LogRecordModel.builder().template("broken").prefix(prefix).identifier(identifier).build();
        }
    }
}
