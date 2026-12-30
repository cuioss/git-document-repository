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

import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;


import de.cuioss.git.document.store.SaveStep;
import org.jspecify.annotations.Nullable;

/**
 * The entry a former save of the draft of a new entry created, the push of which the remote took while its answer
 * was lost (GDR-FORMS-9, GDR-STORE-3).
 *
 * @param number    its running number
 * @param directory its directory
 * @param commitId  the full id of the commit of the former save
 */
record FormerEntry(String number, String directory, String commitId) {

    /**
     * Finds the entry of an attempt: the store tells the step the former save of the draft and the paths it wrote
     * ({@link SaveStep.Attempt#formerSave()}), and the entry is the one directory of a running number among them
     * of the collection. The store answers a save of this draft only, so an entry somebody else created is never
     * taken. A former save that wrote into no directory of a running number or into several names none. An entry
     * whose file the tip lacks is still the entry of the draft: the draft never receives a second number, and the
     * step decides from the status the tip holds for it.
     *
     * @param attempt        the attempt
     * @param numbering      the layout and the numbering of the kind
     * @param draftDirectory the directory of the ULID draft key
     * @param unit           the ULID of the draft
     * @return the entry, or {@code null} for an attempt that is no repeat
     */
    static @Nullable FormerEntry of(SaveStep.Attempt attempt, TransitionStep.Allocation numbering,
            String draftDirectory, String unit) {
        Optional<SaveStep.FormerSave> former = attempt.formerSave();
        if (former.isEmpty() || !draftDirectory.endsWith(unit)) {
            return null;
        }
        String collection = draftDirectory.substring(0, draftDirectory.length() - unit.length());
        Set<String> numbers = new TreeSet<>();
        for (String path : former.get().paths()) {
            int end = path.indexOf('/', collection.length());
            if (path.startsWith(collection) && end != -1) {
                String name = path.substring(collection.length(), end);
                if (RunningNumbers.isNumber(numbering.numbering(), name)) {
                    numbers.add(name);
                }
            }
        }
        if (numbers.size() != 1) {
            return null;
        }
        String number = numbers.iterator().next();
        @Nullable String directory = numbering.layout().directory(number).value();
        return directory == null ? null : new FormerEntry(number, directory, former.get().commitId());
    }

    /**
     * Shows the entry under the key of the draft.
     *
     * @param saved          the attempt of the save
     * @param draftDirectory the directory of the ULID draft key
     * @return the attempt with the files of the entry below the directory of the draft
     */
    SaveStep.Attempt under(SaveStep.Attempt saved, String draftDirectory) {
        return new EntryUnderDraft(saved, draftDirectory, directory);
    }

    /**
     * The path in the entry of a path of the draft.
     *
     * @param path           a path below the directory of the ULID draft key
     * @param draftDirectory that directory
     * @return the same path below the directory of the entry
     */
    String inEntry(String path, String draftDirectory) {
        return directory + path.substring(draftDirectory.length());
    }
}
