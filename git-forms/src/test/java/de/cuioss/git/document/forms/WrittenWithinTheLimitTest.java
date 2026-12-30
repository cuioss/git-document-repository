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

import static de.cuioss.git.document.forms.SchemaValidatorTest.schema;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The work of {@link YamlDocumentCodec} for a value whose YAML would be longer than the reader takes (GDR-FORMS-3):
 * the codec gives the limit of the reader to its writer, which stops there, so the text of such a value is never
 * written in full and measured afterwards. The test counts the code points the writer appended and measures no time.
 * The sizes are the contract and kept as literals.
 */
@DisplayName("What the codec writes of a value beyond the limit (GDR-FORMS-3)")
class WrittenWithinTheLimitTest {

    private static final FormSchema SCHEMA = schema("""
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"lines": {"type": "array", "items": {"type": "string"}}}}
            """);

    @Test
    @DisplayName("GDR-FORMS-3: of a value whose YAML would have 40 million code points the codec writes what fits the"
            + " limit of the reader, and no more")
    void writesNoMoreThanTheLimit() {
        var written = new AtomicLong();
        var codec = new YamlDocumentCodec(SCHEMA, new YamlWriter(written::addAndGet));
        // 400 lines of 100,000 letters: "lines:" and a line feed, then four code points and a line feed around each
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("lines", Collections.nCopies(400, "x".repeat(100_000)));

        var result = codec.encode(data, "item/document.yaml");

        assertAll(
                () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                                "item/document.yaml: the YAML would be longer than 3145728 code points")), result,
                        "a result that names the file and the limit"),
                // 7 code points of the key and 31 whole lines of 100,005 fit below 3,145,728; of the next line the
                // four code points before its text were written, and the text was not
                () -> assertEquals(3_100_166L, written.get(), "31 lines were written and the 32nd was not"));
    }
}
