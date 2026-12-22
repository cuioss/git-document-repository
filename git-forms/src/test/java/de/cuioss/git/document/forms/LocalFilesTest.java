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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The files the main classes read from the local file system (GDR-FORMS-4, GDR-FORMS-16): bounded, and refused with a
 * detail that names the argument or the reference and the problem. The refusal of a symbolic link is asserted through
 * the main classes ({@link VerifyOutputTest}, {@link ListDocumentsTest}).
 * <p>
 * The names and the details are literals, being the vocabulary of the diagnostics; the content is three bytes of text.
 */
@DisplayName("LocalFiles (GDR-FORMS-4, GDR-FORMS-16)")
class LocalFilesTest {

    private static final byte[] CONTENT = "abc".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path temp;

    private static FormsResult<byte[]> malformed(String detail) {
        return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, detail));
    }

    @Test
    @DisplayName("a file within the bound is read, by its path and by a reference relative to a directory")
    void readsWithinTheBound() throws Exception {
        Path directory = temp.toRealPath();
        Files.createDirectory(directory.resolve("schemas"));
        Path file = Files.write(directory.resolve("schemas/a.json"), CONTENT);

        var byPath = LocalFiles.read(null, file, "schema-file", CONTENT.length);
        var byReference = LocalFiles.read(directory, "schemas/a.json", CONTENT.length);

        assertAll(
                () -> assertArrayEquals(CONTENT, byPath.value(), "by its path, at the bound"),
                () -> assertArrayEquals(CONTENT, byReference.value(), "by its reference"));
    }

    @Test
    @DisplayName("a file above the bound, a missing file and a directory are refused, naming the argument or reference")
    void refused() throws Exception {
        Path directory = temp.toRealPath();
        Files.createDirectory(directory.resolve("schemas"));
        Path file = Files.write(directory.resolve("schemas/a.json"), CONTENT);

        assertAll(
                () -> assertEquals(malformed("schema-file: too large, more than 2 bytes"),
                        LocalFiles.read(null, file, "schema-file", CONTENT.length - 1), "one byte above the bound"),
                () -> assertEquals(malformed("schemas/b.json: missing file"),
                        LocalFiles.read(directory, "schemas/b.json", CONTENT.length), "no file"),
                () -> assertEquals(malformed("schemas: not readable"),
                        LocalFiles.read(directory, "schemas", CONTENT.length), "a directory"));
    }

    @Test
    @DisplayName("a reference that is no path of the file system is refused, the detail without the reference")
    void referenceThatIsNoPath() throws Exception {
        var read = LocalFiles.read(temp.toRealPath(), "a\0b", CONTENT.length);

        assertAll(
                () -> assertEquals(malformed("reference: not a valid path"), read, "the problem"),
                () -> assertFalse(String.valueOf(read.detail()).contains("a\0b"), "no part of the reference"));
    }
}
