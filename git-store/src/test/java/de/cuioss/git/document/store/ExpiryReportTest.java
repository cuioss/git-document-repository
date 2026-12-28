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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;


import de.cuioss.git.document.store.StoreWriter.ExpiryReport;
import de.cuioss.git.document.store.StoreWriter.ExpiryReport.Undone;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

@EnableGeneratorController
@DisplayName("ExpiryReport (GDR-STORE-7)")
class ExpiryReportTest {

    private static String name() {
        return StoreReferences.DRAFTS + Generators.letterStrings(4, 12).next();
    }

    @Test
    @DisplayName("GDR-STORE-7: a report without an unreadable draft and an undone step is complete")
    void completeWithoutAnythingLeft() {
        var report = new ExpiryReport(List.of(name()), 0, Set.of());

        assertTrue(report.complete(), "nothing is left for a later run");
    }

    @Test
    @DisplayName("GDR-STORE-7: an unreadable draft makes a report incomplete")
    void unreadableDraftIsIncomplete() {
        var report = new ExpiryReport(List.of(), Generators.integers(1, 100).next(), Set.of());

        assertFalse(report.complete(), "the unreadable draft stays");
    }

    @ParameterizedTest
    @EnumSource(Undone.class)
    @DisplayName("GDR-STORE-7: an undone step makes a report incomplete")
    void undoneStepIsIncomplete(Undone step) {
        var report = new ExpiryReport(List.of(name()), 0, Set.of(step));

        assertAll(
                () -> assertFalse(report.complete(), "the step is left for a later run"),
                () -> assertEquals(Set.of(step), report.undone(), "the step is named"));
    }

    @Test
    @DisplayName("GDR-STORE-7: a report copies its names and steps and cannot be changed")
    void copiesItsComponents() {
        var names = new ArrayList<>(List.of(name()));
        var steps = EnumSet.of(Undone.COLLECTION);
        var report = new ExpiryReport(names, 0, steps);
        var expected = List.copyOf(names);

        names.add(name());
        steps.add(Undone.UPLOADS);

        var deleted = report.deleted();
        var undone = report.undone();
        var further = name();

        assertAll(
                () -> assertEquals(expected, deleted, "a later change of the list does not reach the report"),
                () -> assertEquals(Set.of(Undone.COLLECTION), undone, "nor one of the set"),
                () -> assertThrows(UnsupportedOperationException.class, () -> deleted.add(further)),
                () -> assertThrows(UnsupportedOperationException.class, () -> undone.add(Undone.DRAFTS)));
    }

    @Test
    @DisplayName("GDR-STORE-7: a report refuses null components and a negative number")
    void refusesInvalidComponents() {
        List<String> names = List.of();
        Set<Undone> steps = Set.of();

        assertAll(
                () -> assertThrows(NullPointerException.class, () -> new ExpiryReport(null, 0, steps)),
                () -> assertThrows(NullPointerException.class, () -> new ExpiryReport(names, 0, null)),
                () -> assertThrows(IllegalArgumentException.class, () -> new ExpiryReport(names, -1, steps)));
    }
}
