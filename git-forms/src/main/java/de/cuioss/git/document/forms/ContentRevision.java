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

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;


import de.cuioss.git.document.core.GitTreeEdit;
import org.jspecify.annotations.Nullable;

/**
 * The revision of a document or entry (GDR-FORMS-19): a SHA-256 digest of its content, so a review of it is bound to
 * what the reviewer saw and not to a commit. It covers what {@link ContentChange} counts as content, each file with
 * its path, its mode and its blob id, and leaves out what the library writes itself:
 * <ul>
 * <li>the files of the reserved directory and the generated output;</li>
 * <li>the key {@code gdr.kind} of {@value DocumentLayout#DOCUMENT_FILE}, the form of that file and its mode, which
 * every save writes anew: the file enters with its data;</li>
 * <li>the key {@code gdr.completion} of the part of a stage, whose file enters with its data and its mode: completing
 * or reopening a stage changes no revision, also where it creates or empties the part.</li>
 * </ul>
 * A file of the last two that cannot be decoded enters with its blob id. Every text and every list is written with its
 * length and every value with its type, so no two contents give the digest the same bytes. The order of the keys of a
 * mapping is no content.
 */
final class ContentRevision {

    private static final String ALGORITHM = "SHA-256";

    /** The number of hexadecimal digits of a revision. */
    private static final int LENGTH = 64;

    private ContentRevision() {
        // static calls only
    }

    /**
     * Whether a text has the form of a revision: 64 hexadecimal digits in lower case.
     *
     * @param text the text
     * @return whether it has that form
     */
    static boolean isRevision(String text) {
        return text.length() == LENGTH && TransitionGuards.isLowerCaseHex(text);
    }

    /**
     * The revision of the files of a document or entry.
     *
     * @param side  the files of its directory
     * @param scope the directory and what the library writes into it
     * @return the revision
     */
    static String of(ContentChange.Side side, ContentChange.Scope scope) {
        MessageDigest digest = sha256();
        ContentChange.Side content = side.withoutReserved(scope.directory());
        for (var file : new TreeMap<>(content.blobIds()).entrySet()) {
            String path = file.getKey();
            if (!path.equals(scope.output())) {
                file(digest, content, scope, path, file.getValue());
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void file(MessageDigest digest, ContentChange.Side content, ContentChange.Scope scope,
            String path, String blobId) {
        String name = path.substring(scope.directory().length() + 1);
        if (path.equals(scope.documentPath())) {
            text(digest, name);
            dataOrBlob(digest, data(content, path, Reserved.KIND_KEY), blobId);
            return;
        }
        String mode = String.valueOf(content.modes().get(path));
        if (!scope.isStagePart(path)) {
            text(digest, name);
            text(digest, mode);
            text(digest, blobId);
            return;
        }
        @Nullable Map<String, @Nullable Object> part = data(content, path, Stages.COMPLETION);
        if (part == null || !part.isEmpty() || content.modes().get(path) != GitTreeEdit.Mode.REGULAR_FILE) {
            text(digest, name);
            text(digest, mode);
            dataOrBlob(digest, part, blobId);
        }
    }

    private static @Nullable Map<String, @Nullable Object> data(ContentChange.Side content, String path,
            String libraryKey) {
        Optional<byte[]> read = content.content().apply(path);
        return ContentChange.data(read, libraryKey);
    }

    private static void dataOrBlob(MessageDigest digest, @Nullable Map<String, @Nullable Object> data, String blobId) {
        if (data == null) {
            text(digest, "blob");
            text(digest, blobId);
        } else {
            value(digest, data);
        }
    }

    /** Writes a value of the data model with its type. */
    private static void value(MessageDigest digest, @Nullable Object value) {
        switch (value) {
            case null -> text(digest, "null");
            case Map<?, ?> mapping -> {
                text(digest, "mapping");
                length(digest, mapping.size());
                Map<String, @Nullable Object> sorted = new TreeMap<>();
                mapping.forEach((key, held) -> sorted.put((String) key, held));
                sorted.forEach((key, held) -> {
                    text(digest, key);
                    value(digest, held);
                });
            }
            case List<?> list -> {
                text(digest, "list");
                length(digest, list.size());
                list.forEach(held -> value(digest, held));
            }
            default -> {
                text(digest, value.getClass().getSimpleName());
                text(digest, value.toString());
            }
        }
    }

    private static void text(MessageDigest digest, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        length(digest, bytes.length);
        digest.update(bytes);
    }

    private static void length(MessageDigest digest, int length) {
        digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(length).flip());
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance(ALGORITHM);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("every Java platform provides " + ALGORITHM, e);
        }
    }
}
