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


import de.cuioss.git.document.store.SaveStep;
import org.jspecify.annotations.Nullable;

/**
 * Whether a save writes content of a document or entry other than what the library writes itself (GDR-FORMS-5): the
 * files of its directory before and after are compared, and the difference counts as changed content unless it is
 * one of
 * <ul>
 * <li>the keys {@code gdr.kind} and {@code gdr.state} of {@value DocumentLayout#DOCUMENT_FILE}, which every transition
 * writes;</li>
 * <li>the key {@code gdr.completion} of a part, which a {@code complete} or {@code reopen} of its stage writes;</li>
 * <li>the generated output {@value DocumentLayout#OUTPUT_FILE}, which every save regenerates from the data.</li>
 * </ul>
 * A file of the directory that is added, removed or holds other bytes is changed content, a YAML file of the two
 * above only when its data differ beyond those keys; a file that cannot be decoded counts as changed, and the checks
 * of the save then refuse it. A directory without {@value DocumentLayout#DOCUMENT_FILE} before is a new document or
 * entry, whose content is all new.
 */
final class ContentChange {

    private static final YamlReader YAML = new YamlReader();

    private static final String NOT_A_MAPPING = "not a mapping";

    private ContentChange() {
    }

    /**
     * The files of a directory at one of the two sides of a comparison.
     *
     * @param blobIds the blob id of every file of the directory, by its path
     * @param content the content of a file by its path, empty for an absent file
     */
    record Side(Map<String, String> blobIds, Function<String, Optional<byte[]>> content) {
    }

    /**
     * Whether the attempt of a save writes changed content onto its tip.
     *
     * @param attempt      the attempt
     * @param directory    the directory of the document or entry
     * @param documentPath the path of its {@value DocumentLayout#DOCUMENT_FILE}
     * @param written      the content of that file as the step writes it
     * @param generated    whether the kind generates the output file, which is then no content
     * @return whether the attempt changes content
     */
    static boolean of(SaveStep.Attempt attempt, String directory, String documentPath, byte[] written,
            boolean generated) {
        Function<String, Optional<byte[]>> produced = path -> path.equals(documentPath) ? Optional.of(written)
                : attempt.content(path);
        return between(new Side(attempt.tipBlobIds(directory), attempt::tipContent),
                new Side(attempt.blobIds(directory), produced), directory, documentPath, generated);
    }

    /**
     * Whether the files of a directory differ in content between two sides.
     *
     * @param before       the files before
     * @param after        the files after
     * @param directory    the directory of the document or entry
     * @param documentPath the path of its {@value DocumentLayout#DOCUMENT_FILE}
     * @param generated    whether the kind generates the output file, which is then no content; the output file of a
     *                     kind without a template is a file like any other
     * @return whether the content differs
     */
    static boolean between(Side before, Side after, String directory, String documentPath, boolean generated) {
        @Nullable String output = generated ? directory + "/" + DocumentLayout.OUTPUT_FILE : null;
        Optional<byte[]> document = before.content().apply(documentPath);
        if (document.isEmpty()) {
            return created(after, documentPath, output);
        }
        if (!sameData(document, after.content().apply(documentPath), Reserved.KIND_KEY, Reserved.STATE_KEY)) {
            return true;
        }
        String parts = directory + "/" + DocumentLayout.PARTS_DIRECTORY + "/";
        Set<String> paths = new LinkedHashSet<>(before.blobIds().keySet());
        paths.addAll(after.blobIds().keySet());
        for (String path : paths) {
            if (path.equals(output) || path.equals(documentPath)
                    || Objects.equals(before.blobIds().get(path), after.blobIds().get(path))) {
                continue;
            }
            if (!path.startsWith(parts)
                    || !sameData(before.content().apply(path), after.content().apply(path), Stages.COMPLETION)) {
                return true;
            }
        }
        return false;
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
        @Nullable Map<String, @Nullable Object> data = data(document, Reserved.KIND_KEY, Reserved.STATE_KEY);
        return document.isPresent() && (data == null || !data.isEmpty());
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
