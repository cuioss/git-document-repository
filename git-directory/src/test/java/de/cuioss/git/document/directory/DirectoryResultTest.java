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
package de.cuioss.git.document.directory;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * The invariants and factories of {@link DirectoryResult} (GDR-GEN-3): a success carries a value and no detail, a
 * non-success a non-blank detail and no value; {@link DirectoryResult.PassedOn} carries a non-success outcome of the
 * store only, and {@link DirectoryResult#passOn(StoreResult)} keeps the outcome and the detail of the store result it
 * passes on.
 */
@EnableGeneratorController
@DisplayName("DirectoryResult (GDR-GEN-3)")
class DirectoryResultTest {

    /** Generates a detail text, never blank. */
    private static String detail() {
        return Generators.letterStrings(1, 40).next();
    }

    /** Every outcome of {@code git-directory} except {@link DirectoryOutcome#OK}. */
    private static Stream<DirectoryOutcome> directoryNonSuccesses() {
        return Arrays.stream(DirectoryOutcome.values()).filter(outcome -> outcome != DirectoryOutcome.OK);
    }

    /** Every outcome of {@code git-store} except {@link StoreOutcome#OK}. */
    private static Stream<StoreOutcome> storeNonSuccesses() {
        return Arrays.stream(StoreOutcome.values()).filter(outcome -> outcome != StoreOutcome.OK);
    }

    /** Passes {@code null} where the signature forbids it, to exercise the null checks. */
    private static <T> @Nullable T nullValue() {
        return null;
    }

    @Nested
    @DisplayName("Success")
    class Success {

        @Test
        @DisplayName("GDR-GEN-3: ok carries the value, outcome OK and no detail")
        void okCarriesValue() {
            var value = detail();

            var result = DirectoryResult.ok(value);

            assertAll(
                    () -> assertEquals(DirectoryOutcome.OK, result.outcome(), "the outcome is OK"),
                    () -> assertEquals(value, result.value(), "the value is kept"),
                    () -> assertNull(result.detail(), "a success carries no detail"),
                    () -> assertTrue(result.isOk(), "a success is ok"));
        }

        @Test
        @DisplayName("GDR-GEN-3: a success refuses a detail, ok refuses a null value")
        void refusesDetailAndNullValue() {
            var value = detail();
            var text = detail();
            String nullText = nullValue();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new DirectoryResult<>(DirectoryOutcome.OK, value, text), "a success with a detail"),
                    () -> assertThrows(NullPointerException.class, () -> DirectoryResult.ok(nullText),
                            "ok with a null value"));
        }
    }

    @Nested
    @DisplayName("Non-success")
    class NonSuccess {

        @Test
        @DisplayName("GDR-GEN-3: of carries every non-success outcome with its detail and without value")
        void ofCarriesOutcomeAndDetail() {
            var text = detail();

            assertAll(directoryNonSuccesses().<Executable>map(outcome -> () -> {
                DirectoryResult<String> result = DirectoryResult.of(outcome, text);
                assertAll(
                        () -> assertEquals(outcome, result.outcome(), "the outcome is kept"),
                        () -> assertEquals(text, result.detail(), "the detail is kept"),
                        () -> assertNull(result.value(), "a non-success carries no value"),
                        () -> assertFalse(result.isOk(), "a non-success is not ok"));
            }));
        }

        @Test
        @DisplayName("GDR-GEN-3: a non-success refuses no detail, a blank detail and a value")
        void refusesMissingDetailAndValue() {
            var value = detail();
            var text = detail();

            assertAll(Stream.<Executable>of(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new DirectoryResult<String>(DirectoryOutcome.NOT_BINDABLE, null, null), "no detail"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new DirectoryResult<String>(DirectoryOutcome.NOT_BINDABLE, null, " "),
                            "a blank detail"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new DirectoryResult<>(DirectoryOutcome.ENTRY_REQUIRED, value, text), "a value"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> DirectoryResult.of(DirectoryOutcome.ENTRY_REQUIRED, " "),
                            "of with a blank detail")));
        }

        @Test
        @DisplayName("GDR-GEN-3: of refuses OK, the canonical constructor a null outcome")
        void refusesOkAndNullOutcome() {
            var text = detail();
            DirectoryResult.Outcome nullOutcome = nullValue();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> DirectoryResult.of(DirectoryOutcome.OK, text), "of with OK"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new DirectoryResult<String>(nullOutcome, null, text), "a null outcome"));
        }
    }

    @Nested
    @DisplayName("PassedOn")
    class PassedOn {

        @Test
        @DisplayName("GDR-GEN-3: PassedOn refuses OK and null")
        void refusesOkAndNull() {
            StoreResult.Outcome nullOutcome = nullValue();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new DirectoryResult.PassedOn(StoreOutcome.OK), "a success is not passed on"),
                    () -> assertThrows(NullPointerException.class, () -> new DirectoryResult.PassedOn(nullOutcome),
                            "a null outcome"));
        }

        @Test
        @DisplayName("GDR-GEN-3: passOn keeps the outcome and the detail of the store result, without value")
        void passOnKeepsOutcomeAndDetail() {
            var text = detail();

            assertAll(storeNonSuccesses().<Executable>map(outcome -> () -> {
                DirectoryResult<String> result = DirectoryResult.passOn(StoreResult.of(outcome, text));
                assertAll(
                        () -> assertEquals(new DirectoryResult.PassedOn(outcome), result.outcome(),
                                "the store outcome is passed on"),
                        () -> assertEquals(text, result.detail(), "the store detail is kept"),
                        () -> assertNull(result.value(), "a passed-on non-success carries no value"),
                        () -> assertFalse(result.isOk(), "a passed-on non-success is not ok"));
            }));
        }

        @Test
        @DisplayName("GDR-GEN-3: passOn keeps a Git outcome the store passed on, with its detail")
        void passOnKeepsGitOutcomeOfStore() {
            var text = detail();
            StoreResult<String> storeResult = StoreResult.passOn(GitResult.of(GitOutcome.NOT_FOUND, text));

            DirectoryResult<String> result = DirectoryResult.passOn(storeResult);

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(new StoreResult.PassedOn(GitOutcome.NOT_FOUND)),
                            result.outcome(), "the Git outcome passed on by the store is passed on"),
                    () -> assertEquals(text, result.detail(), "the Git detail is kept"));
        }

        @Test
        @DisplayName("GDR-GEN-3: passOn refuses a store success and null")
        void passOnRefusesSuccessAndNull() {
            var success = StoreResult.ok(detail());
            StoreResult<String> nullResult = nullValue();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> DirectoryResult.passOn(success),
                            "a success is not passed on"),
                    () -> assertThrows(NullPointerException.class, () -> DirectoryResult.passOn(nullResult),
                            "a null result"));
        }
    }
}
