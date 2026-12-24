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
package de.cuioss.git.document.messaging.inbox;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.SaveStep;

/**
 * The removal of files from the branch of one recipient (GDR-INBOX-4, GDR-INBOX-5), decided on every attempt from the
 * files the tip of that attempt holds.
 * <p>
 * The draft of a removal puts an empty marker at the path of its own key, a path no other write uses, and the step
 * deletes the marker together with the files. So the save never conflicts with a message that arrives, is marked done
 * or is removed meanwhile, and a removal that finds nothing left writes no commit.
 */
final class Removal implements SaveStep {

    private final String marker;
    private final BiPredicate<String, String> removes;
    private int removed;

    /**
     * Creates the removal.
     *
     * @param key     the key of the write
     * @param removes whether a file of the tip leaves the branch, asked with its path and its blob id
     */
    Removal(DocumentKey key, BiPredicate<String, String> removes) {
        this.marker = MessageFile.path(key);
        this.removes = removes;
    }

    /** The edits of the draft: the marker. */
    List<GitTreeEdit> draft() {
        return List.of(new GitTreeEdit.Put(marker, new byte[0]));
    }

    @Override
    public Outcome apply(Attempt attempt) {
        List<GitTreeEdit> edits = new ArrayList<>();
        for (Map.Entry<String, String> file : attempt.tipBlobIds("").entrySet()) {
            if (removes.test(file.getKey(), file.getValue())) {
                edits.add(new GitTreeEdit.Delete(file.getKey()));
            }
        }
        removed = edits.size();
        edits.add(new GitTreeEdit.Delete(marker));
        return new Edits(edits, Map.of());
    }

    /** The number of files the last attempt removed. */
    int removed() {
        return removed;
    }
}
