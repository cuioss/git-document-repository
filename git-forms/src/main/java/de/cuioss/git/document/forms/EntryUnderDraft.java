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
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.SaveStep;
import org.jspecify.annotations.Nullable;

/**
 * The attempt of a save that repeats the first save of a new entry of a numbered kind (GDR-FORMS-9): the former save
 * wrote the entry into the directory of its running number, and the draft still names it by the directory of its ULID
 * key. This view shows the files of the entry under the directory of the draft, so the checks of the step read the
 * entry as the tip holds it, with what the draft changed since on top.
 * <p>
 * A file below the directory of the draft is the one the attempt holds there, else the file at the same path below
 * the directory of the entry. The tip holds no file below the directory of the draft, so every question about the tip
 * there is answered from the directory of the entry. Every other path and directory is answered by the attempt as it
 * is; the directory of the entry stays visible under its own name too.
 */
final class EntryUnderDraft implements SaveStep.Attempt {

    private final SaveStep.Attempt attempt;
    private final String draftDirectory;
    private final String entryDirectory;

    /**
     * Creates the view.
     *
     * @param attempt        the attempt of the save
     * @param draftDirectory the directory of the ULID key of the draft
     * @param entryDirectory the directory of the running number the former save wrote the entry into
     */
    EntryUnderDraft(SaveStep.Attempt attempt, String draftDirectory, String entryDirectory) {
        this.attempt = attempt;
        this.draftDirectory = draftDirectory;
        this.entryDirectory = entryDirectory;
    }

    /** The path below the directory of the entry for a path at or below the directory of the draft, else none. */
    private @Nullable String inEntry(String path) {
        if (path.equals(draftDirectory) || path.startsWith(draftDirectory + "/")) {
            return entryDirectory + path.substring(draftDirectory.length());
        }
        return null;
    }

    private String inDraft(String entryPath) {
        return draftDirectory + entryPath.substring(entryDirectory.length());
    }

    @Override
    public @Nullable String tip() {
        return attempt.tip();
    }

    @Override
    public Optional<byte[]> tipContent(String path) {
        @Nullable String entry = inEntry(path);
        return attempt.tipContent(entry == null ? path : entry);
    }

    @Override
    public Optional<byte[]> content(String path) {
        Optional<byte[]> own = attempt.content(path);
        @Nullable String entry = inEntry(path);
        return own.isPresent() || entry == null ? own : attempt.content(entry);
    }

    @Override
    public Optional<GitTreeEdit.Mode> mode(String path) {
        Optional<GitTreeEdit.Mode> own = attempt.mode(path);
        @Nullable String entry = inEntry(path);
        return own.isPresent() || entry == null ? own : attempt.mode(entry);
    }

    @Override
    public List<String> paths(String directory) {
        @Nullable String entry = inEntry(directory);
        if (entry == null) {
            return attempt.paths(directory);
        }
        TreeSet<String> paths = new TreeSet<>(attempt.paths(directory));
        for (String path : attempt.paths(entry)) {
            paths.add(inDraft(path));
        }
        return new ArrayList<>(paths);
    }

    @Override
    public Map<String, String> tipBlobIds(String directory) {
        @Nullable String entry = inEntry(directory);
        return entry == null ? attempt.tipBlobIds(directory) : joined(Map.of(), attempt.tipBlobIds(entry));
    }

    @Override
    public Map<String, String> blobIds(String directory) {
        return joined(directory, attempt::blobIds);
    }

    @Override
    public Map<String, GitTreeEdit.Mode> tipModes(String directory) {
        @Nullable String entry = inEntry(directory);
        return entry == null ? attempt.tipModes(directory) : joined(Map.of(), attempt.tipModes(entry));
    }

    @Override
    public Map<String, GitTreeEdit.Mode> modes(String directory) {
        return joined(directory, attempt::modes);
    }

    @Override
    public Optional<SaveStep.FormerSave> formerSave() {
        return attempt.formerSave();
    }

    private <T> Map<String, T> joined(String directory, Function<String, Map<String, T>> read) {
        @Nullable String entry = inEntry(directory);
        return entry == null ? read.apply(directory) : joined(read.apply(directory), read.apply(entry));
    }

    /** The files of the entry under the directory of the draft, a file of the draft in the place of the entry's. */
    private <T> Map<String, T> joined(Map<String, T> ofDraft, Map<String, T> ofEntry) {
        Map<String, T> joined = new TreeMap<>();
        ofEntry.forEach((path, value) -> joined.put(inDraft(path), value));
        joined.putAll(ofDraft);
        return joined;
    }
}
