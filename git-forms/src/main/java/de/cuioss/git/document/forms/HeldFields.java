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

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;


import org.jspecify.annotations.Nullable;

/**
 * The fields of one attempt of a save whose value the tip of the attempt does not hold already: the rule by which a
 * person field (GDR-FORMS-13), a tag field (GDR-FORMS-10) and a link field restricted to named catalogs
 * (GDR-FORMS-12) tell a value that stays from one that is newly entered.
 * <p>
 * The data of the tip are read once per attempt, and only when a check asks: a save none of whose fields needs the
 * comparison never reads them. A value of the tip is held only where the tip holds it in a field of the same format;
 * a tip the schema no longer accepts has no annotations, and neither has one whose check was not decided within a
 * bound ({@link MatchBudget}), so there every string of the tip counts ({@link LinkFields#strings}): what a stored
 * document holds may stay, whatever the schema says of it now. An instance serves one attempt on the saving thread.
 */
final class HeldFields {

    private final Supplier<FormsResult<Map<String, @Nullable Object>>> tip;
    private final SchemaValidator validator;
    private final FormSchema schema;

    private @Nullable FormsResult<Map<String, @Nullable Object>> read;
    private SchemaValidator.@Nullable Evaluation evaluated;

    /**
     * Creates the comparison of one attempt.
     *
     * @param tip       reads the data of the tip of the attempt joined with its parts, empty data when the tip holds
     *                  no file of the document; called at most once
     * @param validator the validator
     * @param schema    the schema of the kind
     */
    HeldFields(Supplier<FormsResult<Map<String, @Nullable Object>>> tip, SchemaValidator validator, FormSchema schema) {
        this.tip = tip;
        this.validator = validator;
        this.schema = schema;
    }

    /**
     * The fields of one format whose value is newly entered, as {@link LinkFields#entered} counts it.
     *
     * @param fields every field of the format of {@code values}
     * @param values the valid data of the attempt
     * @param format the format of the fields
     * @return {@link FormsOutcome#OK} with the newly entered fields, in the order of {@code fields}; or the non-success
     *         of the read of the tip data
     */
    FormsResult<List<LinkFields.Field>> entered(List<LinkFields.Field> fields, Map<String, @Nullable Object> values,
            String format) {
        FormsResult<Map<String, @Nullable Object>> data = read;
        if (data == null) {
            data = tip.get();
            read = data;
        }
        if (!data.isOk()) {
            return new FormsResult<>(data.outcome(), null, data.detail());
        }
        Map<String, @Nullable Object> before = Objects.requireNonNull(data.value());
        SchemaValidator.Evaluation evaluation = evaluated;
        if (evaluation == null) {
            evaluation = validator.evaluate(schema, before);
            evaluated = evaluation;
        }
        return FormsResult.ok(LinkFields.entered(fields, values, held(evaluation, before, format), before));
    }

    /**
     * The values of the tip that count as held: the fields of the format of a tip the schema accepts; and every
     * string of a tip the schema no longer accepts or whose check was not decided within a bound
     * ({@link MatchBudget}), neither of which has annotations. No save makes a document beyond a bound, so such a tip
     * was written under another schema or by another writer than the library, and reading its strings needs no
     * evaluation.
     */
    private static List<LinkFields.Field> held(SchemaValidator.Evaluation evaluation,
            Map<String, @Nullable Object> before, String format) {
        return evaluation.validation() instanceof ValidationResult.Valid
                ? LinkFields.collect(before, evaluation.formats(), format) : LinkFields.strings(before);
    }
}
