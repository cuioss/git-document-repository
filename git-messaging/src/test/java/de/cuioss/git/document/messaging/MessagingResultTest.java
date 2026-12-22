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
package de.cuioss.git.document.messaging;

import static de.cuioss.git.document.messaging.MessagingFixtures.pseudonym;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.List;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The closed outcome list and the three shapes that carry an outcome (GDR-GEN-3, GDR-MSG-7): the result of a call, the
 * result of a channel and the report of one delivery, each with the invariants its constructor keeps.
 */
@EnableGeneratorController
@DisplayName("Outcomes and results (GDR-GEN-3, GDR-MSG-7)")
class MessagingResultTest {

    private static final String DETAIL = "a detail that names a rule";
    private static final CommunicationType TEAMS = MessagingFixtures.TEAMS;

    @Nested
    @DisplayName("MessagingOutcome")
    class Outcomes {

        @Test
        @DisplayName("GDR-MSG-7: OK is the success of a call, DELIVERED and DELIVERED_BY_FALLBACK those of a delivery")
        void successes() {
            var successes = EnumSet.noneOf(MessagingOutcome.class);
            for (MessagingOutcome outcome : MessagingOutcome.values()) {
                if (outcome.isSuccess()) {
                    successes.add(outcome);
                }
            }

            assertAll("the successes",
                    () -> assertEquals(EnumSet.of(MessagingOutcome.OK, MessagingOutcome.DELIVERED,
                            MessagingOutcome.DELIVERED_BY_FALLBACK), successes, "exactly these three"),
                    () -> assertFalse(new MessagingResult.PassedOn(StoreOutcome.UNAVAILABLE).isSuccess(),
                            "an outcome passed on is none"));
        }

        @Test
        @DisplayName("an outcome is named by its constant, a passed-on one by the constant it passes on")
        void names() {
            assertAll("the names",
                    () -> assertEquals("DROPPED", MessagingResult.name(MessagingOutcome.DROPPED), "own"),
                    () -> assertEquals("MALFORMED",
                            MessagingResult.name(new MessagingResult.PassedOn(StoreOutcome.MALFORMED)), "of the store"),
                    () -> assertEquals("CONFLICT", MessagingResult.name(new MessagingResult.PassedOn(
                            new StoreResult.PassedOn(GitOutcome.CONFLICT))), "of Git"));
        }

        @Test
        @DisplayName("a success of the store is not passed on")
        void successIsNotPassedOn() {
            StoreResult<String> success = StoreResult.ok("value");
            StoreResult.Outcome noOutcome = nothing();
            StoreResult<String> noResult = nothing();

            assertAll("neither as an outcome nor as a result",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new MessagingResult.PassedOn(StoreOutcome.OK), "outcome"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> MessagingResult.passOn(success), "result of a call"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> ChannelResult.passOn(success), "result of a channel"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new MessagingResult.PassedOn(noOutcome), "a null outcome"),
                    () -> assertThrows(NullPointerException.class, () -> MessagingResult.passOn(noResult),
                            "a null result of a call"),
                    () -> assertThrows(NullPointerException.class, () -> ChannelResult.passOn(noResult),
                            "a null result of a channel"));
        }
    }

    @Nested
    @DisplayName("MessagingResult")
    class Results {

        @Test
        @DisplayName("GDR-GEN-3: a success carries its value and no detail")
        void success() {
            var value = List.of("value");

            var result = MessagingResult.ok(value);

            assertAll("a success",
                    () -> assertTrue(result.isOk(), "OK"),
                    () -> assertSame(value, result.value(), "the value"),
                    () -> assertNull(result.detail(), "no detail"));
        }

        @Test
        @DisplayName("GDR-GEN-3: a non-success carries a detail and no value")
        void nonSuccess() {
            MessagingResult<String> own = MessagingResult.of(MessagingOutcome.NO_CHANNEL, DETAIL);
            MessagingResult<String> passed = MessagingResult
                    .passOn(StoreResult.passOn(GitResult.of(GitOutcome.UNREACHABLE, DETAIL)));

            assertAll("non-successes",
                    () -> assertEquals(new MessagingResult<String>(MessagingOutcome.NO_CHANNEL, null, DETAIL), own,
                            "of the own list"),
                    () -> assertFalse(own.isOk(), "no success"),
                    () -> assertEquals(new MessagingResult.PassedOn(new StoreResult.PassedOn(GitOutcome.UNREACHABLE)),
                            passed.outcome(), "the outcome passed on"),
                    () -> assertEquals(DETAIL, passed.detail(), "with the detail of the store"));
        }

        @Test
        @DisplayName("GDR-GEN-3: the result refuses a success with a detail and a non-success without one or with a value")
        void invariants() {
            String noValue = nothing();
            MessagingResult.Outcome noOutcome = nothing();

            assertAll("each broken invariant",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new MessagingResult<>(MessagingOutcome.OK, "value", DETAIL), "a success with a detail"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new MessagingResult<String>(MessagingOutcome.NO_CHANNEL, null, null), "no detail"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new MessagingResult<String>(MessagingOutcome.NO_CHANNEL, null, " "), "a blank detail"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new MessagingResult<>(MessagingOutcome.NO_CHANNEL, "value", DETAIL),
                            "a non-success with a value"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new MessagingResult<String>(MessagingOutcome.DELIVERED, null, null),
                            "the success of a delivery as the outcome of a call"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> MessagingResult.of(MessagingOutcome.OK, DETAIL), "OK through of"),
                    () -> assertThrows(NullPointerException.class, () -> MessagingResult.ok(noValue), "a null value"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new MessagingResult<String>(noOutcome, null, DETAIL), "a null outcome"));
        }
    }

    @Nested
    @DisplayName("ChannelResult (GDR-MSG-5)")
    class ChannelResults {

        @Test
        @DisplayName("GDR-MSG-5: a channel reports DELIVERED, FAILED, UNAVAILABLE or a store outcome it passes on")
        void outcomesOfChannel() {
            var passed = ChannelResult.passOn(StoreResult.of(StoreOutcome.REFUSED, DETAIL));

            assertAll("the four outcomes",
                    () -> assertEquals(new ChannelResult(MessagingOutcome.DELIVERED, null), ChannelResult.delivered(),
                            "delivered"),
                    () -> assertTrue(ChannelResult.delivered().isDelivered(), "a delivery"),
                    () -> assertEquals(new ChannelResult(MessagingOutcome.FAILED, DETAIL),
                            ChannelResult.failed(DETAIL), "failed"),
                    () -> assertEquals(new ChannelResult(MessagingOutcome.UNAVAILABLE, DETAIL),
                            ChannelResult.unavailable(DETAIL), "unavailable"),
                    () -> assertFalse(ChannelResult.failed(DETAIL).isDelivered(), "a failure is no delivery"),
                    () -> assertEquals(new ChannelResult(new MessagingResult.PassedOn(StoreOutcome.REFUSED), DETAIL),
                            passed, "passed on with its detail"));
        }

        @ParameterizedTest
        @EnumSource(value = MessagingOutcome.class, names = {"DELIVERED", "FAILED", "UNAVAILABLE"},
                mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("GDR-MSG-5: every other outcome of the list is none a channel reports")
        void refusesOutcomeOfNoChannel(MessagingOutcome outcome) {
            var thrown = assertThrows(IllegalArgumentException.class, () -> new ChannelResult(outcome, DETAIL));

            assertEquals("not an outcome of a channel: " + outcome, thrown.getMessage(), "the rule");
        }

        @Test
        @DisplayName("a delivery carries no detail, a failure needs one")
        void invariants() {
            MessagingResult.Outcome noOutcome = nothing();

            assertAll("each broken invariant",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new ChannelResult(MessagingOutcome.DELIVERED, DETAIL), "a delivery with a detail"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new ChannelResult(MessagingOutcome.FAILED, null), "a failure without a detail"),
                    () -> assertThrows(IllegalArgumentException.class, () -> ChannelResult.unavailable(" "),
                            "a blank detail"),
                    () -> assertThrows(NullPointerException.class, () -> new ChannelResult(noOutcome, DETAIL),
                            "a null outcome"));
        }
    }

    @Nested
    @DisplayName("DeliveryReport (GDR-MSG-7)")
    class Reports {

        static Stream<Arguments> wellFormed() {
            return Stream.of(
                    Arguments.of(MessagingOutcome.DELIVERED, TEAMS, null, true),
                    Arguments.of(MessagingOutcome.DELIVERED_BY_FALLBACK, CommunicationType.EMAIL, null, true),
                    Arguments.of(MessagingOutcome.DROPPED, CommunicationType.EMAIL, DETAIL, false),
                    Arguments.of(MessagingOutcome.NO_ADDRESS, null, DETAIL, false),
                    Arguments.of(MessagingOutcome.FAILED, CommunicationType.EMAIL, DETAIL, false),
                    Arguments.of(new MessagingResult.PassedOn(StoreOutcome.UNAVAILABLE), null, DETAIL, false));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("wellFormed")
        @DisplayName("GDR-MSG-7: a report names the requested type, the outcome and the used type")
        void wellFormedReport(MessagingResult.Outcome outcome, @Nullable CommunicationType used, @Nullable String detail,
                boolean delivered) {
            String recipient = pseudonym();

            var report = new DeliveryReport(recipient, TEAMS, outcome, used, detail);

            assertAll("the report",
                    () -> assertEquals(delivered, report.isDelivered(), "delivered"),
                    () -> assertEquals("DeliveryReport[requested=teams, outcome=" + MessagingResult.name(outcome)
                            + ", used=" + (used == null ? null : used.id()) + "]", report.toString(),
                            "the rendering names the types and the outcome"),
                    () -> assertFalse(report.toString().contains(recipient), "never the recipient"));
        }

        static Stream<Arguments> illFormed() {
            return Stream.of(
                    Arguments.of("OK, the outcome of a call", MessagingOutcome.OK, TEAMS, null),
                    Arguments.of("a delivery with a detail", MessagingOutcome.DELIVERED, TEAMS, DETAIL),
                    Arguments.of("a non-success without a detail", MessagingOutcome.NO_ADDRESS, null, null),
                    Arguments.of("a non-success with a blank detail", MessagingOutcome.NO_ADDRESS, null, " "),
                    Arguments.of("DELIVERED over another type", MessagingOutcome.DELIVERED, CommunicationType.EMAIL,
                            null),
                    Arguments.of("DELIVERED without a type", MessagingOutcome.DELIVERED, null, null),
                    Arguments.of("DELIVERED_BY_FALLBACK over the requested type",
                            MessagingOutcome.DELIVERED_BY_FALLBACK, TEAMS, null),
                    Arguments.of("DELIVERED_BY_FALLBACK without a type", MessagingOutcome.DELIVERED_BY_FALLBACK, null,
                            null),
                    Arguments.of("DROPPED without a type", MessagingOutcome.DROPPED, null, DETAIL));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("illFormed")
        @DisplayName("GDR-MSG-7: a report whose used type or detail does not fit its outcome is refused")
        void illFormedReport(String name, MessagingResult.Outcome outcome, @Nullable CommunicationType used,
                @Nullable String detail) {
            String recipient = pseudonym();

            assertThrows(IllegalArgumentException.class, () -> new DeliveryReport(recipient, TEAMS, outcome, used,
                    detail), name);
        }

        @Test
        @DisplayName("a null recipient, requested type or outcome is refused with a NullPointerException")
        void refusesNullComponents() {
            String recipient = pseudonym();
            String noRecipient = nothing();
            CommunicationType noType = nothing();
            MessagingResult.Outcome noOutcome = nothing();

            assertAll("each required component",
                    () -> assertThrows(NullPointerException.class, () -> new DeliveryReport(noRecipient, TEAMS,
                            MessagingOutcome.NO_ADDRESS, null, DETAIL), "recipient"),
                    () -> assertThrows(NullPointerException.class, () -> new DeliveryReport(recipient, noType,
                            MessagingOutcome.NO_ADDRESS, null, DETAIL), "requested"),
                    () -> assertThrows(NullPointerException.class, () -> new DeliveryReport(recipient, TEAMS, noOutcome,
                            null, DETAIL), "outcome"));
        }
    }

    /** A {@code null} typed as a non-null value, without a cast. */
    private static <T> @Nullable T nothing() {
        return null;
    }
}
