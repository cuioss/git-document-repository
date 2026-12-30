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
import java.util.Objects;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;

/**
 * The decision of the person directory about the newly entered person fields of a save (GDR-FORMS-13). A current
 * member ({@link PersonEntry.Member}) passes. A former member, a {@link StoreOutcome#MALFORMED} pseudonym and the
 * passed-on {@link GitOutcome#NOT_FOUND} of a pseudonym without entry are a {@link Violation} at the pointer of the
 * field with the message {@value TransitionStep#NOT_A_CURRENT_MEMBER}, which never carries the value. Every other
 * non-success of the directory ends the check with its outcome passed on.
 */
final class PersonFields {

    /** The outcome the directory passes on for a pseudonym without entry. */
    private static final StoreResult.Outcome NO_ENTRY = new StoreResult.PassedOn(GitOutcome.NOT_FOUND);

    private final PersonDirectory persons;

    /**
     * Creates the check over a directory.
     *
     * @param persons the person directory
     */
    PersonFields(PersonDirectory persons) {
        this.persons = Objects.requireNonNull(persons, "persons");
    }

    /**
     * Asks the directory about fields.
     *
     * @param entered the newly entered person fields
     * @return {@link FormsOutcome#OK} with the violations, possibly none, or the passed-on non-success of the
     *         directory
     */
    FormsResult<List<Violation>> check(List<LinkFields.Field> entered) {
        List<Violation> violations = new ArrayList<>();
        for (LinkFields.Field field : entered) {
            StoreResult<PersonEntry> entry = persons.entry(field.text());
            boolean member = entry.isOk() && entry.value() instanceof PersonEntry.Member;
            if (!member) {
                if (!entry.isOk() && !notAMember(entry.outcome())) {
                    return FormsResult.passOn(entry);
                }
                violations.add(new Violation(field.pointer(), TransitionStep.NOT_A_CURRENT_MEMBER));
            }
        }
        return FormsResult.ok(violations);
    }

    /** Whether a non-success of the directory says that a pseudonym names no current member. */
    private static boolean notAMember(StoreResult.Outcome outcome) {
        return outcome == StoreOutcome.MALFORMED || NO_ENTRY.equals(outcome);
    }
}
