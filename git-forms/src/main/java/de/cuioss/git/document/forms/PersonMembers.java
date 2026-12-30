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


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;

/**
 * Decides whether the newly entered person fields of a document name current members (GDR-FORMS-13), through the
 * {@link PersonDirectory} of the application.
 * <p>
 * A value passes when the directory answers {@link StoreOutcome#OK} with a {@link PersonEntry.Member}. A
 * {@link PersonEntry.FormerMember}, a {@link StoreOutcome#MALFORMED} pseudonym and the passed-on
 * {@link GitOutcome#NOT_FOUND} of a pseudonym without entry are a {@link Violation} at the pointer of the field with
 * the message {@value TransitionStep#NOT_A_CURRENT_MEMBER}, which never carries the value. Every other non-success,
 * among them the {@link StoreOutcome#UNAVAILABLE} of a directory that is not attached or is stale, ends the check with
 * its outcome passed on. The directory answers from memory, so the check calls no remote service while a save holds
 * its locks.
 */
final class PersonMembers {

    /** The outcome the directory passes on for a pseudonym without entry. */
    private static final StoreResult.Outcome NO_ENTRY = new StoreResult.PassedOn(GitOutcome.NOT_FOUND);

    private final PersonDirectory persons;

    /**
     * Creates the check over a directory.
     *
     * @param persons the person directory of the application
     */
    PersonMembers(PersonDirectory persons) {
        this.persons = persons;
    }

    /**
     * Checks the newly entered person fields.
     *
     * @param entered the fields whose value the tip does not hold
     * @return {@link FormsOutcome#OK} with one violation per field that names no current member, empty when every
     *         field names one; or the first other non-success of the directory, passed on
     */
    FormsResult<List<Violation>> check(List<LinkFields.Field> entered) {
        List<Violation> violations = new ArrayList<>();
        for (LinkFields.Field field : entered) {
            StoreResult<PersonEntry> entry = persons.entry(field.text());
            boolean member = entry.isOk() && entry.value() instanceof PersonEntry.Member;
            if (member) {
                continue;
            }
            if (!entry.isOk() && !notAMember(entry.outcome())) {
                return FormsResult.passOn(entry);
            }
            violations.add(new Violation(field.pointer(), TransitionStep.NOT_A_CURRENT_MEMBER));
        }
        return FormsResult.ok(violations);
    }

    /** Whether a non-success of the directory says that a pseudonym names no current member. */
    private static boolean notAMember(StoreResult.Outcome outcome) {
        return outcome == StoreOutcome.MALFORMED || NO_ENTRY.equals(outcome);
    }
}
