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
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The values of the tip that count as held when a save names a person ({@link HeldFields}): the person fields of a tip
 * the schema accepts, and every string of a tip it no longer accepts or whose check was not decided within its budget,
 * each in its field. The schema and the data are the contract and kept as literals.
 */
@DisplayName("The held values of a tip (GDR-FORMS-13)")
class HeldFieldsTest {

    private static final String PERSON = "gdr-person";

    /** A person field, a plain text and a tree whose two branches describe the same children. */
    private static final FormSchema SCHEMA = schema("""
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"owner": {"type": "string", "format": "gdr-person"},
                            "note": {"type": "string"},
                            "tree": {"$ref": "#/$defs/node"}},
             "$defs": {"node": {"type": "object",
               "allOf": [{"properties": {"children": {"type": "array", "items": {"$ref": "#/$defs/node"}}}},
                         {"properties": {"children": {"items": {"$ref": "#/$defs/node"}}}}]}}}
            """);

    private static final List<LinkFields.Field> OWNER = List.of(new LinkFields.Field("/owner", "p-1"));

    /** A tip that holds the pseudonym in the person field, beside a tree. */
    private static Map<String, @Nullable Object> tip(@Nullable Object tree) {
        Map<String, @Nullable Object> tip = new LinkedHashMap<>();
        tip.put("owner", "p-1");
        tip.put("tree", tree);
        return tip;
    }

    private static Map<String, @Nullable Object> chain(int levels) {
        Map<String, @Nullable Object> node = new LinkedHashMap<>();
        if (levels > 1) {
            node.put("children", List.of(chain(levels - 1)));
        }
        return node;
    }

    private static List<LinkFields.Field> entered(Map<String, @Nullable Object> tip) {
        Map<String, @Nullable Object> attempt = new LinkedHashMap<>(tip);
        attempt.put("tree", chain(1));
        var held = new HeldFields(() -> FormsResult.ok(tip), new SchemaValidator(), SCHEMA);
        return held.entered(OWNER, attempt, PERSON).value();
    }

    @Test
    @DisplayName("GDR-FORMS-13: a tip the schema accepts holds the values of its person fields")
    void validTip() {
        assertEquals(List.of(), entered(tip(chain(2))), "the person stood in the field of the tip");
    }

    @Test
    @DisplayName("GDR-FORMS-13: a tip the schema no longer accepts holds every string in its field")
    void invalidTip() {
        assertEquals(List.of(), entered(tip("no tree")), "the pseudonym stood in the field of the tip");
    }

    @Test
    @DisplayName("GDR-FORMS-13: a tip whose check is beyond its budget holds every string in its field")
    void undecidedTip() {
        assertEquals(List.of(), entered(tip(chain(40))), "the pseudonym stood in the field of the tip");
    }

    @Test
    @DisplayName("GDR-FORMS-13: a tip whose check is beyond its budget holds no value at a field it did not hold it in")
    void undecidedTipHoldsNothingElsewhere() {
        Map<String, @Nullable Object> tip = tip(chain(40));
        tip.put("owner", "p-2");
        tip.put("note", "p-1");

        assertEquals(OWNER, entered(tip), "the field held another value, so the person is newly entered");
    }
}
