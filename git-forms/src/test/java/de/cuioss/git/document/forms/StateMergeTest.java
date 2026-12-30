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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The merge of the file a transition writes onto the tip (GDR-FORMS-5): the tip's file, with the draft's value of every
 * key the draft changed against its base and the id of the kind (GDR-FORMS-15). The file holds no state, which lies in
 * the status of the document. The documents are literals, being the rule.
 */
@DisplayName("StateMerge (GDR-FORMS-5)")
class StateMergeTest {

    private static final String GDR = "gdr";

    /** The id of the kind every merge records. */
    private static final String KIND = "item";

    /** The reserved block a merge writes for a document without attached files: the kind. */
    private static final Map<String, Object> BLOCK = Map.of("kind", KIND);

    private static Map<String, Object> entry(String name) {
        return Map.of("name", name, "media-type", "application/pdf", "size", 1L);
    }

    @Test
    @DisplayName("GDR-FORMS-5: a transition whose draft changes no key writes the tip's file with the kind")
    void unchangedDraft() {
        var base = Map.<String, Object>of("title", "First", GDR, BLOCK);
        var draft = Map.<String, Object>of("title", "First", GDR, BLOCK);
        var tip = Map.<String, Object>of("title", "Changed", GDR, BLOCK);

        assertEquals(Map.of("title", "Changed", GDR, BLOCK), StateMerge.merge(tip, draft, base, KIND),
                "the tip's title kept");
    }

    @Test
    @DisplayName("GDR-FORMS-5: a changed key takes the draft's value, an untouched one the tip's, compared deeply")
    void changedAndUntouchedKeys() {
        var base = Map.<String, Object>of("title", "First", "owner", "a", "tags", List.of("x"));
        var draft = Map.<String, Object>of("title", "First", "owner", "b", "tags", List.of("x"));
        var tip = Map.<String, Object>of("title", "Theirs", "owner", "c", "tags", List.of("y"));

        assertEquals(Map.of("title", "Theirs", "owner", "b", "tags", List.of("y"), GDR, BLOCK),
                StateMerge.merge(tip, draft, base, KIND), "the draft wins only where it changed");
    }

    @Test
    @DisplayName("GDR-FORMS-5: a key the draft added is taken, a key it deleted is removed")
    void addedAndDeletedKeys() {
        var base = Map.<String, Object>of("title", "First", "note", "old");
        var draft = Map.<String, Object>of("title", "First", "extra", "new");
        var tip = Map.<String, Object>of("title", "First", "note", "old", "other", "kept");

        assertEquals(Map.of("title", "First", "extra", "new", "other", "kept", GDR, BLOCK),
                StateMerge.merge(tip, draft, base, KIND), "added taken, deleted removed, the tip's own kept");
    }

    @Test
    @DisplayName("GDR-FORMS-5: without a file on the tip the draft is written with the kind, and a state it names is not")
    void noTipFile() {
        var draft = Map.<String, Object>of("title", "New", GDR, Map.of("kind", KIND, "state", "old"));

        assertEquals(Map.of("title", "New", GDR, BLOCK), StateMerge.merge(null, draft, Map.of(), KIND),
                "the draft with the kind; no draft writes a state");
    }

    @Test
    @DisplayName("GDR-FORMS-3: a field named state is data like every other and is merged, not overwritten")
    void fieldNamedStateIsData() {
        var base = Map.<String, Object>of("state", "Bavaria");
        var draft = Map.<String, Object>of("state", "Hesse");
        var tip = Map.<String, Object>of("state", "Bavaria", GDR, BLOCK);

        assertEquals(Map.of("state", "Hesse", GDR, BLOCK), StateMerge.merge(tip, draft, base, KIND),
                "the field keeps the draft's value");
    }

    @Test
    @DisplayName("GDR-FORMS-3: attached files are merged per file: the tip's entries with those the draft changed")
    void attachedFilesMergePerFile() {
        var base = Map.<String, Object>of(GDR, Map.of("files", Map.of("A", entry("a.pdf"), "B", entry("b.pdf"))));
        var draft = Map.<String, Object>of(GDR, Map.of("files", Map.of("A", entry("a.pdf"), "C", entry("c.pdf"))));
        var tip = Map.<String, Object>of(GDR, Map.of(
                "files", Map.of("A", entry("renamed.pdf"), "B", entry("b.pdf"), "D", entry("d.pdf"))));

        assertEquals(Map.of(GDR, Map.of("kind", KIND, "files",
                        Map.of("A", entry("renamed.pdf"), "C", entry("c.pdf"), "D", entry("d.pdf")))),
                StateMerge.merge(tip, draft, base, KIND),
                "the draft's added file and its removal are taken, the tip's own change and file kept");
    }

    @Test
    @DisplayName("GDR-FORMS-3: entries of attached files that are no mapping are kept, for the check of the save to refuse")
    void malformedEntriesAreKept() {
        var tip = Map.<String, Object>of(GDR, BLOCK);
        var malformedTip = Map.<String, Object>of(GDR, Map.of("kind", KIND, "files", 7));
        var malformedDraft = Map.<String, Object>of(GDR, Map.of("kind", KIND, "files", "invalid"));
        var merged = StateMerge.merge(tip, malformedDraft, tip, KIND);

        assertAll(
                () -> assertEquals(Map.of(GDR, Map.of("kind", KIND, "files", "invalid")),
                        StateMerge.merge(null, malformedDraft, Map.of(), KIND), "of a draft without a tip"),
                () -> assertEquals(Map.of(GDR, Map.of("kind", KIND, "files", "invalid")), merged,
                        "of a draft, where the tip holds no entries"),
                () -> assertEquals(Map.of(GDR, Map.of("kind", KIND, "files", 7)),
                        StateMerge.merge(malformedTip, tip, tip, KIND), "of the tip"),
                () -> assertEquals(List.of(new Violation("/gdr/files", AttachmentChecks.NOT_AN_ENTRY)),
                        AttachmentChecks.violations(merged, List.of()),
                        "the check of the save sees the value and refuses it"));
    }

    @Test
    @DisplayName("GDR-FORMS-3: a draft writes no other key of the reserved block, and no files when none is left")
    void draftWritesNoOtherReservedKey() {
        var base = Map.<String, Object>of(GDR, Map.of("files", Map.of("A", entry("a.pdf"))));
        var draft = Map.<String, Object>of(GDR, Map.of("other", "forged"));
        var tip = Map.<String, Object>of(GDR, Map.of("files", Map.of("A", entry("a.pdf")), "other", "kept"));

        assertAll(
                () -> assertEquals(Map.of(GDR, Map.of("kind", KIND, "other", "kept")),
                        StateMerge.merge(tip, draft, base, KIND),
                        "the tip's other key stays, the last file removed leaves no files"),
                () -> assertEquals(Map.of(GDR, BLOCK), StateMerge.merge(null, draft, Map.of(), KIND),
                        "without a tip the block holds the kind only"));
    }

    @Test
    @DisplayName("GDR-FORMS-15: the merge records the kind of the save, whatever kind the draft names")
    void kindOfTheSaveIsRecorded() {
        var base = Map.<String, Object>of("title", "First");
        var draft = Map.<String, Object>of("title", "First", GDR, Map.of("kind", "forged"));

        assertAll(
                () -> assertEquals(Map.of("title", "First", GDR, BLOCK), StateMerge.merge(base, draft, base, KIND),
                        "onto a tip that records no kind"),
                () -> assertEquals(Map.of("title", "First", GDR, BLOCK),
                        StateMerge.merge(null, draft, Map.of(), KIND), "without a tip"));
    }
}
