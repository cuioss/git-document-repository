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
package de.cuioss.git.document.timestamp;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import de.cuioss.tools.logging.LogRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * GDR-GEN-4: the {@link LogRecord} holder {@link GitTimestampLogMessages}, read by reflection over its nested classes.
 * Every record carries the prefix {@value GitTimestampLogMessages#PREFIX}, its identifier lies in the CUI range of its
 * level (INFO 1-99, WARN 100-199, ERROR 200-299) and no identifier is used twice. The test reads no document.
 */
@DisplayName("GDR-GEN-4: the log records of git-timestamp")
class GitTimestampLogMessagesTest {

    /** The CUI identifier range of each level, by the simple name of its nested class. */
    private static final Map<String, Range> RANGES = Map.of(
            "INFO", new Range(1, 99),
            "WARN", new Range(100, 199),
            "ERROR", new Range(200, 299));

    /** An inclusive range of identifiers. */
    private record Range(int lowest, int highest) {

        boolean contains(int identifier) {
            return identifier >= lowest && identifier <= highest;
        }
    }

    /** One record of the holder with the level it is declared under. */
    private record Declared(String level, String name, LogRecord logRecord) {
    }

    private static List<Declared> declared() throws IllegalAccessException {
        List<Declared> found = new ArrayList<>();
        for (Class<?> level : GitTimestampLogMessages.class.getDeclaredClasses()) {
            for (Field field : level.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) && LogRecord.class.isAssignableFrom(field.getType())) {
                    found.add(new Declared(level.getSimpleName(), field.getName(), (LogRecord) field.get(null)));
                }
            }
        }
        return found;
    }

    @Test
    @DisplayName("GDR-GEN-4: every record carries the prefix and an identifier in the range of its level")
    void shouldKeepEveryIdentifierInRangeOfItsLevel() throws IllegalAccessException {
        var records = declared();

        assertFalse(records.isEmpty(), "the holder declares records");
        assertAll(records.stream().map(entry -> (Executable) () -> {
            var range = RANGES.get(entry.level());
            assertNotNull(range, () -> entry.level() + "." + entry.name() + " is declared under a known level");
            assertEquals(GitTimestampLogMessages.PREFIX, entry.logRecord().getPrefix(),
                    () -> "prefix of " + entry.level() + "." + entry.name());
            int identifier = entry.logRecord().getIdentifier();
            assertTrue(range.contains(identifier), () -> entry.level() + "." + entry.name() + " has identifier "
                    + identifier + ", outside " + range.lowest() + "-" + range.highest());
        }));
    }

    @Test
    @DisplayName("GDR-GEN-4: no identifier is used twice within the module")
    void shouldKeepIdentifiersUnique() throws IllegalAccessException {
        var records = declared();

        var byIdentifier = records.stream().collect(Collectors.groupingBy(entry -> entry.logRecord().getIdentifier(),
                Collectors.mapping(entry -> entry.level() + "." + entry.name(), Collectors.toList())));
        var duplicated = byIdentifier.entrySet().stream().filter(entry -> entry.getValue().size() > 1)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

        assertFalse(records.isEmpty(), "the holder declares records");
        assertTrue(duplicated.isEmpty(), () -> "identifiers used twice: " + duplicated);
    }
}
