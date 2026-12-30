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

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.SaveStep;
import org.jspecify.annotations.Nullable;

/**
 * Whether a save writes content of a document or entry other than what the library writes itself (GDR-FORMS-5): the
 * files of its directory before and after are compared, and the difference counts as changed content unless it is
 * one of
 * <ul>
 * <li>the key {@code gdr.kind} of {@value DocumentLayout#DOCUMENT_FILE}, which every transition writes;</li>
 * <li>the files of the reserved directory of the document or entry ({@link DocumentLayout#isReserved}), the status
 * ({@link DocumentStatus}) among them, which are the library's;</li>
 * <li>the key {@code gdr.completion} of the part of a stage, which a {@code complete} or {@code reopen} of the stage
 * writes, also into a part that did not exist; in a part no stage owns the key is content;</li>
 * <li>the generated output {@value DocumentLayout#OUTPUT_FILE}, which every save regenerates from the data.</li>
 * </ul>
 * A file of the directory that is added, removed or holds other bytes is changed content, and so is a file whose
 * mode differs, whatever it holds, but for {@value DocumentLayout#DOCUMENT_FILE} and the generated output, which
 * every save writes as regular files; a YAML file of the two above only when its data differ beyond those keys; a file
 * that cannot be decoded counts as changed, and the checks
 * of the save then refuse it. A directory without {@value DocumentLayout#DOCUMENT_FILE} before is a new document or
 * entry, whose content is all new.
 */
final class ContentChange {

    private static final YamlReader YAML = new YamlReader();

    private static final String NOT_A_MAPPING = "not a mapping";

    private static final String YAML_FILE = ".yaml";

    private ContentChange() {
    }

    /**
     * The files of a directory at one of the two sides of a comparison.
     *
     * @param blobIds the blob id of every file of the directory, by its path
     * @param modes   the mode of every file of the directory, by its path
     * @param content the content of a file by its path, empty for an absent file
     */
    record Side(Map<String, String> blobIds, Map<String, GitTreeEdit.Mode> modes,
    Function<String, Optional<byte[]>> content) {

        /** A directory without files. */
        static final Side EMPTY = new Side(Map.of(), Map.of(), _ -> Optional.empty());

        /**
         * The side without the files of the reserved directory of the document or entry, which are the library's and
         * no content ({@link DocumentLayout#isReserved}).
         */
        Side withoutReserved(String directory) {
            return new Side(DocumentLayout.content(blobIds, directory), DocumentLayout.content(modes, directory),
                    content);
        }

        /** The files of a directory as an attempt holds them, or a saved commit read as one. */
        static Side of(SaveStep.Attempt attempt, String directory) {
            return new Side(attempt.blobIds(directory), attempt.modes(directory), attempt::content);
        }
    }

    /**
     * The directory that is compared and what the library writes into it.
     *
     * @param directory    the directory of the document or entry
     * @param documentPath the path of its {@value DocumentLayout#DOCUMENT_FILE}
     * @param generated    whether the kind generates the output file, which is then no content; the output file of a
     *                     kind without a template is a file like any other
     * @param stageParts   the properties of the parts of the stages of the workflow: only in their files does the
     *                     library write {@code gdr.completion}
     */
    record Scope(String directory, String documentPath, boolean generated, Set<String> stageParts) {

        /** The path of the generated output, or {@code null} for a kind that generates none. */
        @Nullable
        String output() {
            return generated ? directory + "/" + DocumentLayout.OUTPUT_FILE : null;
        }

        /** Whether a path is the file of the part of a stage. */
        boolean isStagePart(String path) {
            String parts = directory + "/" + DocumentLayout.PARTS_DIRECTORY + "/";
            return path.startsWith(parts) && path.endsWith(YAML_FILE) && stageParts
                    .contains(path.substring(parts.length(), path.length() - YAML_FILE.length()));
        }
    }

    /**
     * Whether the attempt of a save writes changed content onto its tip.
     *
     * @param attempt the attempt
     * @param written the content of {@value DocumentLayout#DOCUMENT_FILE} as the step writes it
     * @param scope   the directory of the document or entry and what the library writes into it
     * @return whether the attempt changes content
     */
    static boolean of(SaveStep.Attempt attempt, byte[] written, Scope scope) {
        Function<String, Optional<byte[]>> produced = path -> path.equals(scope.documentPath())
                ? Optional.of(written) : attempt.content(path);
        String directory = scope.directory();
        return between(new Side(attempt.tipBlobIds(directory), attempt.tipModes(directory), attempt::tipContent),
                new Side(attempt.blobIds(directory), attempt.modes(directory), produced), scope);
    }

    /**
     * Whether the files of a directory differ in content between two sides.
     *
     * @param before the files before
     * @param after  the files after
     * @param scope  the directory of the document or entry and what the library writes into it
     * @return whether the content differs
     */
    static boolean between(Side before, Side after, Scope scope) {
        return betweenContent(before.withoutReserved(scope.directory()), after.withoutReserved(scope.directory()),
                scope);
    }

    /** Whether two sides without the files of the reserved directory differ in content. */
    private static boolean betweenContent(Side before, Side after, Scope scope) {
        String documentPath = scope.documentPath();
        @Nullable String output = scope.output();
        if (modeChanged(before, after, documentPath, output)) {
            return true;
        }
        Optional<byte[]> document = before.content().apply(documentPath);
        if (document.isEmpty()) {
            return created(after, documentPath, output);
        }
        if (!sameData(document, after.content().apply(documentPath), Reserved.KIND_KEY)) {
            return true;
        }
        Set<String> paths = new LinkedHashSet<>(before.blobIds().keySet());
        paths.addAll(after.blobIds().keySet());
        for (String path : paths) {
            if (path.equals(output) || path.equals(documentPath)
                    || Objects.equals(before.blobIds().get(path), after.blobIds().get(path))) {
                continue;
            }
            if (!scope.isStagePart(path) || !samePart(before.content().apply(path), after.content().apply(path))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a file has another mode after than before, a new file counting as a regular one before: the mode of a
     * file is content whatever the file holds, so a file made executable or a link with its bytes unchanged is a
     * change, and so is a file created as one. The document file and the generated output are left out: every save
     * writes both itself, as regular files, so their modes are the library's and never what a call or a draft holds.
     */
    private static boolean modeChanged(Side before, Side after, String documentPath, @Nullable String output) {
        return after.modes().entrySet().stream()
                .filter(file -> !file.getKey().equals(documentPath) && !file.getKey().equals(output))
                .anyMatch(file -> file.getValue() != before.modes().getOrDefault(file.getKey(),
                        GitTreeEdit.Mode.REGULAR_FILE));
    }

    /**
     * Whether a document or entry that did not exist is created with content: with a file beside its
     * {@value DocumentLayout#DOCUMENT_FILE} and its generated output, or with more in that file than the kind and the
     * state the library writes. A file that is no mapping counts as content.
     */
    private static boolean created(Side after, String documentPath, @Nullable String output) {
        if (after.blobIds().keySet().stream().anyMatch(path -> !path.equals(documentPath) && !path.equals(output))) {
            return true;
        }
        Optional<byte[]> document = after.content().apply(documentPath);
        @Nullable Map<String, @Nullable Object> data = data(document, Reserved.KIND_KEY);
        return document.isPresent() && (data == null || !data.isEmpty());
    }

    /**
     * Whether the part of a stage holds the same data on both sides once {@code gdr.completion} is left out. A part
     * that is absent holds none, so a part the operation of its stage creates with the completion alone is no
     * content.
     */
    private static boolean samePart(Optional<byte[]> before, Optional<byte[]> after) {
        @Nullable Map<String, @Nullable Object> one = before.isEmpty() ? Map.of() : data(before, Stages.COMPLETION);
        @Nullable Map<String, @Nullable Object> other = after.isEmpty() ? Map.of() : data(after, Stages.COMPLETION);
        return one != null && one.equals(other);
    }

    /** Whether two YAML files hold the same data once the named keys of {@code gdr} are left out of both. */
    private static boolean sameData(Optional<byte[]> before, Optional<byte[]> after, String... libraryKeys) {
        @Nullable Map<String, @Nullable Object> one = data(before, libraryKeys);
        @Nullable Map<String, @Nullable Object> other = data(after, libraryKeys);
        return one != null && one.equals(other);
    }

    /** The data of a YAML file without the named keys of {@code gdr}, or {@code null} for no file or no mapping. */
    private static @Nullable Map<String, @Nullable Object> data(Optional<byte[]> content, String... libraryKeys) {
        @Nullable String text = content.map(YamlReader::decodeUtf8).orElse(null);
        if (text == null) {
            return null;
        }
        FormsResult<Map<String, @Nullable Object>> read = YAML.readMapping(text, NOT_A_MAPPING);
        if (!read.isOk()) {
            return null;
        }
        Map<String, @Nullable Object> data = new LinkedHashMap<>(Objects.requireNonNull(read.value()));
        for (String key : libraryKeys) {
            Reserved.remove(data, key);
        }
        return data;
    }
}
