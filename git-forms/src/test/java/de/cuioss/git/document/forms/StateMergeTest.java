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
 * key the draft changed against its base, and the new state. The documents are literals, being the rule.
 */
@DisplayName("StateMerge (GDR-FORMS-5)")
class StateMergeTest {

    private static final String GDR = "gdr";

    private static Map<String, Object> state(String state) {
        return Map.of("state", state);
    }

    private static Map<String, Object> entry(String name) {
        return Map.of("name", name, "media-type", "application/pdf", "size", 1L);
    }

    @Test
    @DisplayName("GDR-FORMS-5: a state-only transition writes the tip with the new state under the reserved key")
    void stateOnly() {
        var base = Map.<String, Object>of("title", "First", GDR, state("review"));
        var draft = Map.<String, Object>of("title", "First", GDR, state("draft"));
        var tip = Map.<String, Object>of("title", "Changed", GDR, state("review"));

        assertEquals(Map.of("title", "Changed", GDR, state("draft")), StateMerge.merge(tip, draft, base, "draft"),
                "the tip's title kept");
    }

    @Test
    @DisplayName("GDR-FORMS-5: a changed key takes the draft's value, an untouched one the tip's, compared deeply")
    void changedAndUntouchedKeys() {
        var base = Map.<String, Object>of("title", "First", "owner", "a", "tags", List.of("x"));
        var draft = Map.<String, Object>of("title", "First", "owner", "b", "tags", List.of("x"));
        var tip = Map.<String, Object>of("title", "Theirs", "owner", "c", "tags", List.of("y"));

        assertEquals(Map.of("title", "Theirs", "owner", "b", "tags", List.of("y"), GDR, state("review")),
                StateMerge.merge(tip, draft, base, "review"), "the draft wins only where it changed");
    }

    @Test
    @DisplayName("GDR-FORMS-5: a key the draft added is taken, a key it deleted is removed")
    void addedAndDeletedKeys() {
        var base = Map.<String, Object>of("title", "First", "note", "old");
        var draft = Map.<String, Object>of("title", "First", "extra", "new");
        var tip = Map.<String, Object>of("title", "First", "note", "old", "other", "kept");

        assertEquals(Map.of("title", "First", "extra", "new", "other", "kept", GDR, state("review")),
                StateMerge.merge(tip, draft, base, "review"), "added taken, deleted removed, the tip's own kept");
    }

    @Test
    @DisplayName("GDR-FORMS-5: without a file on the tip the draft is written with the state")
    void noTipFile() {
        var draft = Map.<String, Object>of("title", "New", GDR, state("old"));

        assertEquals(Map.of("title", "New", GDR, state("review")), StateMerge.merge(null, draft, Map.of(), "review"),
                "the draft with the state");
    }

    @Test
    @DisplayName("GDR-FORMS-3: a field named state is data like every other and is merged, not overwritten")
    void fieldNamedStateIsData() {
        var base = Map.<String, Object>of("state", "Bavaria");
        var draft = Map.<String, Object>of("state", "Hesse");
        var tip = Map.<String, Object>of("state", "Bavaria", GDR, state("draft"));

        assertEquals(Map.of("state", "Hesse", GDR, state("review")), StateMerge.merge(tip, draft, base, "review"),
                "the field keeps the draft's value, the workflow state is under the reserved key");
    }

    @Test
    @DisplayName("GDR-FORMS-3: attached files are merged per file: the tip's entries with those the draft changed")
    void attachedFilesMergePerFile() {
        var base = Map.<String, Object>of(GDR, Map.of("state", "draft",
                "files", Map.of("A", entry("a.pdf"), "B", entry("b.pdf"))));
        var draft = Map.<String, Object>of(GDR, Map.of("state", "draft",
                "files", Map.of("A", entry("a.pdf"), "C", entry("c.pdf"))));
        var tip = Map.<String, Object>of(GDR, Map.of("state", "draft",
                "files", Map.of("A", entry("renamed.pdf"), "B", entry("b.pdf"), "D", entry("d.pdf"))));

        assertEquals(Map.of(GDR, Map.of("state", "review", "files",
                        Map.of("A", entry("renamed.pdf"), "C", entry("c.pdf"), "D", entry("d.pdf")))),
                StateMerge.merge(tip, draft, base, "review"),
                "the draft's added file and its removal are taken, the tip's own change and file kept");
    }

    @Test
    @DisplayName("GDR-FORMS-3: entries of attached files that are no mapping are kept, for the check of the save to refuse")
    void malformedEntriesAreKept() {
        var tip = Map.<String, Object>of(GDR, Map.of("state", "draft"));
        var malformedTip = Map.<String, Object>of(GDR, Map.of("state", "draft", "files", 7));
        var malformedDraft = Map.<String, Object>of(GDR, Map.of("state", "draft", "files", "invalid"));
        var merged = StateMerge.merge(tip, malformedDraft, tip, "review");

        assertAll(
                () -> assertEquals(Map.of(GDR, Map.of("state", "review", "files", "invalid")),
                        StateMerge.merge(null, malformedDraft, Map.of(), "review"), "of a draft without a tip"),
                () -> assertEquals(Map.of(GDR, Map.of("state", "review", "files", "invalid")), merged,
                        "of a draft, where the tip holds no entries"),
                () -> assertEquals(Map.of(GDR, Map.of("state", "review", "files", 7)),
                        StateMerge.merge(malformedTip, tip, tip, "review"), "of the tip"),
                () -> assertEquals(List.of(new Violation("/gdr/files", AttachmentChecks.NOT_AN_ENTRY)),
                        AttachmentChecks.violations(merged, List.of()),
                        "the check of the save sees the value and refuses it"));
    }

    @Test
    @DisplayName("GDR-FORMS-3: a draft writes no other key of the reserved block, and no files when none is left")
    void draftWritesNoOtherReservedKey() {
        var base = Map.<String, Object>of(GDR, Map.of("state", "draft", "files", Map.of("A", entry("a.pdf"))));
        var draft = Map.<String, Object>of(GDR, Map.of("state", "draft", "kind", "forged"));
        var tip = Map.<String, Object>of(GDR, Map.of("state", "draft", "files", Map.of("A", entry("a.pdf")),
                "kind", "kept"));

        assertAll(
                () -> assertEquals(Map.of(GDR, Map.of("state", "review", "kind", "kept")),
                        StateMerge.merge(tip, draft, base, "review"),
                        "the tip's other key stays, the last file removed leaves no files"),
                () -> assertEquals(Map.of(GDR, Map.of("state", "review")),
                        StateMerge.merge(null, draft, Map.of(), "review"),
                        "without a tip the block holds the state only"));
    }
}
