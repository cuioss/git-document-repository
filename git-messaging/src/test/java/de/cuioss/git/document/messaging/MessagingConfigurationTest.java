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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The section {@code messaging} of the configuration (GDR-MSG-4, GDR-MSG-5, GDR-MSG-6): its keys, their defaults
 * and every refusal, each {@link StoreOutcome#MALFORMED} with a detail naming the key and never a configured value.
 * <p>
 * The keys and the details are the contract and therefore literals.
 */
@EnableGeneratorController
@DisplayName("MessagingConfiguration (GDR-MSG-4, GDR-MSG-5, GDR-MSG-6)")
class MessagingConfigurationTest {

    private static final String TEMPLATE = "https://app.example/{alias}/{kind}/{id}";

    private static MessagingConfiguration read(Map<String, ?> section) {
        StoreResult<MessagingConfiguration> result = MessagingConfiguration.from(Map.of("messaging", section));
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value());
    }

    /** A section with the template and one further key. */
    private static Map<String, Object> section(String key, @Nullable Object value) {
        Map<String, Object> section = new LinkedHashMap<>();
        section.put("link-template", TEMPLATE);
        section.put(key, Objects.requireNonNull(value));
        return section;
    }

    @Test
    @DisplayName("GDR-MSG-6: without messaging.fallback the chain is email, then internal, and no type has a channel")
    void defaults() {
        var configuration = read(Map.of("link-template", "  " + TEMPLATE + " "));

        assertAll("the defaults",
                () -> assertEquals(List.of(CommunicationType.EMAIL, CommunicationType.INTERNAL),
                        configuration.fallback(), "the default chain"),
                () -> assertEquals(Map.of(), configuration.channels(), "no mapping"));
    }

    @Test
    @DisplayName("GDR-MSG-6: messaging.fallback is read in its order, and an empty list turns the fallback off")
    void fallbackInOrder() {
        var chain = read(section("fallback", List.of("teams", "internal", "email")));
        var off = read(section("fallback", List.of()));

        assertAll("the chains",
                () -> assertEquals(List.of(CommunicationType.of("teams"), CommunicationType.INTERNAL,
                        CommunicationType.EMAIL), chain.fallback(), "the configured order"),
                () -> assertEquals(List.of(), off.fallback(), "off"));
    }

    @Test
    @DisplayName("GDR-MSG-5: messaging.channels maps each type to one channel id, several types to one channel")
    void channelsMapping() {
        Map<String, String> channels = new LinkedHashMap<>();
        channels.put("teams", "chat");
        channels.put("sms", "chat");
        channels.put("internal", "inbox");

        var configuration = read(section("channels", channels));

        Map<CommunicationType, String> mapped = configuration.channels();
        assertAll("the mapping",
                () -> assertEquals(Map.of(CommunicationType.of("teams"), "chat", CommunicationType.of("sms"), "chat",
                        CommunicationType.INTERNAL, "inbox"), configuration.channels(), "each type and its channel"),
                () -> assertEquals(List.of(CommunicationType.of("teams"), CommunicationType.of("sms"),
                                CommunicationType.INTERNAL), List.copyOf(configuration.channels().keySet()),
                        "in configuration order"),
                () -> assertThrows(UnsupportedOperationException.class,
                        () -> mapped.put(CommunicationType.EMAIL, "mail"), "immutable"));
    }

    @Test
    @DisplayName("GDR-MSG-6: the section inbox of git-messaging-inbox is no unknown key")
    void acceptsTheSectionOfTheInbox() {
        var configuration = read(section("inbox", Map.of("retention", "P30D")));

        assertEquals(MessagingConfiguration.DEFAULT_FALLBACK, configuration.fallback());
    }

    static Stream<Arguments> refused() {
        String secret = GitGenerators.distinctTexts().next();
        return Stream.of(
                Arguments.of("no section", Map.of(), "messaging.link-template is missing"),
                Arguments.of("a section that is no map", Map.of("messaging", secret), "messaging is malformed"),
                Arguments.of("no template", Map.of("messaging", Map.of("fallback", List.of())),
                        "messaging.link-template is missing"),
                Arguments.of("a template that is no text", Map.of("messaging", Map.of("link-template", 7)),
                        "messaging.link-template is malformed"),
                Arguments.of("a blank template", Map.of("messaging", Map.of("link-template", "  ")),
                        "messaging.link-template is malformed"),
                Arguments.of("a template without an absolute link",
                        Map.of("messaging", Map.of("link-template", "/" + secret + "/{id}")),
                        "messaging.link-template: not an absolute link"),
                Arguments.of("a misspelt fallback", Map.of("messaging", section("falback", List.of())),
                        "messaging.falback is unknown"),
                Arguments.of("a misspelt template", Map.of("messaging", Map.of("link-templat", secret)),
                        "messaging.link-templat is unknown"),
                Arguments.of("an unknown key of more than one line",
                        Map.of("messaging", section(secret + "\n", List.of())), "messaging: a key is unknown"),
                Arguments.of("a key that is no text", Map.of("messaging", Map.of(7, "email")),
                        "messaging: a key is unknown"),
                Arguments.of("a fallback that is no list", Map.of("messaging", section("fallback", secret)),
                        "messaging.fallback is malformed"),
                Arguments.of("a fallback entry that is no text",
                        Map.of("messaging", section("fallback", List.of("email", 3))),
                        "messaging.fallback[1] is malformed"),
                Arguments.of("a fallback entry that is no id",
                        Map.of("messaging", section("fallback", List.of(secret + " !"))),
                        "messaging.fallback[0] is malformed"),
                Arguments.of("a fallback naming a type twice",
                        Map.of("messaging", section("fallback", Arrays.asList("email", "internal", "email"))),
                        "messaging.fallback[2]: a type named twice"),
                Arguments.of("channels that are no map", Map.of("messaging", section("channels", List.of(secret))),
                        "messaging.channels is malformed"),
                Arguments.of("a channels key that is no id",
                        Map.of("messaging", section("channels", Map.of(secret + " !", "mail"))),
                        "messaging.channels: a key is no id of a communication type"),
                Arguments.of("a channels key that is no text",
                        Map.of("messaging", section("channels", Map.of(4, "mail"))),
                        "messaging.channels: a key is no id of a communication type"),
                Arguments.of("a channel id that is no text",
                        Map.of("messaging", section("channels", Map.of("email", List.of(secret)))),
                        "messaging.channels.email is malformed"),
                Arguments.of("a blank channel id", Map.of("messaging", section("channels", Map.of("email", " "))),
                        "messaging.channels.email is malformed"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refused")
    @DisplayName("GDR-NFR-3: a malformed section is MALFORMED, the detail naming the key and never a value")
    void refusesMalformedSection(String name, Map<String, ?> configuration, String detail) {
        StoreResult<MessagingConfiguration> result = MessagingConfiguration.from(configuration);

        assertAll(name,
                () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), "malformed"),
                () -> assertEquals(detail, result.detail(), "the detail"),
                () -> assertNull(result.value(), "no section"));
    }

    @Test
    @DisplayName("a null configuration is refused with a NullPointerException")
    void refusesNull() {
        Map<String, Object> configuration = nothing();

        assertThrows(NullPointerException.class, () -> MessagingConfiguration.from(configuration));
    }

    /** A {@code null} typed as a non-null value, without a cast. */
    private static <T> @Nullable T nothing() {
        return null;
    }
}
