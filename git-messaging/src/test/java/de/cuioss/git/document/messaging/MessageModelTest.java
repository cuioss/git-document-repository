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

import static de.cuioss.git.document.messaging.MessagingFixtures.address;
import static de.cuioss.git.document.messaging.MessagingFixtures.body;
import static de.cuioss.git.document.messaging.MessagingFixtures.link;
import static de.cuioss.git.document.messaging.MessagingFixtures.pseudonym;
import static de.cuioss.git.document.messaging.MessagingFixtures.sender;
import static de.cuioss.git.document.messaging.MessagingFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.Optional;
import java.util.stream.Stream;


import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The model of a message: the communication type (GDR-MSG-2), the body with its rules (GDR-MSG-1) and the two forms of
 * a delivery (GDR-MSG-3). The ids, the limit and the rules are the contract and therefore literals.
 */
@EnableGeneratorController
@DisplayName("The model of a message (GDR-MSG-1, GDR-MSG-2, GDR-MSG-3)")
class MessageModelTest {

    private static final URI LINK = URI.create("https://app.example/register/note/N-0042");

    @Nested
    @DisplayName("CommunicationType (GDR-MSG-2)")
    class Types {

        @Test
        @DisplayName("GDR-MSG-2: the constants INTERNAL and EMAIL carry the ids internal and email")
        void constants() {
            assertAll("the two types every application has",
                    () -> assertEquals("internal", CommunicationType.INTERNAL.id(), "INTERNAL"),
                    () -> assertEquals("email", CommunicationType.EMAIL.id(), "EMAIL"),
                    () -> assertTrue(CommunicationType.INTERNAL.isInternal(), "INTERNAL is internal"),
                    () -> assertFalse(CommunicationType.EMAIL.isInternal(), "EMAIL is not"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"teams", "SMS_2", "chat-tool", "internal"})
        @DisplayName("GDR-MSG-2: a type is an open id of the catalog, equal to the type of the same id")
        void openIds(String id) {
            var type = CommunicationType.of(id);

            assertAll("the type of an id",
                    () -> assertEquals(id, type.id(), "the id as written"),
                    () -> assertEquals(new CommunicationType(id), type, "equal by id"),
                    () -> assertEquals("internal".equals(id), type.isInternal(), "internal by id"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", "e mail", "e/mail", "email:", "e.mail", "émail"})
        @DisplayName("an id outside the form of a catalog id is refused, the message naming the rule only")
        void refusesMalformedId(String id) {
            var thrown = assertThrows(IllegalArgumentException.class, () -> CommunicationType.of(id));

            assertEquals("communication type: id: not of the form [A-Za-z0-9_-]+", thrown.getMessage(), "the rule");
        }

        @Test
        @DisplayName("a null id is refused with a NullPointerException")
        void refusesNullId() {
            String id = nothing();

            assertThrows(NullPointerException.class, () -> CommunicationType.of(id));
        }
    }

    @Nested
    @DisplayName("MessageBody (GDR-MSG-1)")
    class Bodies {

        @Test
        @DisplayName("GDR-MSG-1: a body with a subject, a text and a link breaks no rule, an empty text included")
        void acceptsBody() {
            assertAll("accepted",
                    () -> assertEquals(Optional.empty(), body().refusal(), "a generated body"),
                    () -> assertEquals(Optional.empty(), new MessageBody(word(), "", link()).refusal(),
                            "an empty text"));
        }

        static Stream<Arguments> atTheLimit() {
            int limit = MessageBody.MAX_BYTES;
            return Stream.of(
                    Arguments.of("one octet below the limit", "s", "x".repeat(limit - 2), false),
                    Arguments.of("at the limit in one-octet characters", "s", "x".repeat(limit - 1), false),
                    Arguments.of("one octet above the limit", "s", "x".repeat(limit), true),
                    Arguments.of("at the limit in two-octet characters", "s", "x" + "ä".repeat((limit - 2) / 2), false),
                    Arguments.of("above the limit only in octets", "s", "ä".repeat(limit / 2), true),
                    Arguments.of("a subject that fills the limit alone", "s".repeat(limit), "", false),
                    Arguments.of("a subject above the limit alone", "s".repeat(limit + 1), "", true));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("atTheLimit")
        @DisplayName("GDR-MSG-1: the subject and the text together are at most 64 KiB in UTF-8")
        void boundsSubjectAndText(String name, String subject, String text, boolean tooLarge) {
            var refusal = new MessageBody(subject, text, link()).refusal();

            assertEquals(tooLarge ? Optional.of(MessageBody.TOO_LARGE) : Optional.empty(), refusal, name);
        }

        /** The detail a caller reads for a subject of more than one line. */
        private static final String SEVERAL_LINES = "body: subject: a control character or a line separator";

        static Stream<Arguments> brokenRules() {
            return Stream.of(
                    Arguments.of(new MessageBody("subject", "text", null), "body: no document link"),
                    Arguments.of(new MessageBody("", "text", link()), "body: subject: blank"),
                    Arguments.of(new MessageBody(" \t", "text", link()), "body: subject: blank"),
                    Arguments.of(new MessageBody("two\nlines", "text", link()), SEVERAL_LINES),
                    Arguments.of(new MessageBody("carriage\rreturn", "text", link()), SEVERAL_LINES),
                    Arguments.of(new MessageBody("nul\u0000", "text", link()), SEVERAL_LINES),
                    Arguments.of(new MessageBody("next\u0085line", "text", link()), SEVERAL_LINES),
                    Arguments.of(new MessageBody("line\u2028separator", "text", link()), SEVERAL_LINES),
                    Arguments.of(new MessageBody("paragraph\u2029separator", "text", link()),
                            SEVERAL_LINES),
                    Arguments.of(new MessageBody("subject", "x".repeat(MessageBody.MAX_BYTES), link()),
                            "body: larger than 64 KiB"));
        }

        @ParameterizedTest(name = "{1}")
        @MethodSource("brokenRules")
        @DisplayName("GDR-MSG-1: a body that breaks a rule is named by the rule, never by a part of the body")
        void namesBrokenRule(MessageBody body, String rule) {
            assertEquals(Optional.of(rule), body.refusal(), "the rule");
        }

        @Test
        @DisplayName("GDR-MSG-1: a subject of one line may hold any other character")
        void acceptsSubjectOfOneLine() {
            assertEquals(Optional.empty(), new MessageBody("Ärger – naïve façade 文書 \uD83D\uDCC4", "", link()).refusal(),
                    "letters, punctuation and a supplementary character");
        }

        @Test
        @DisplayName("GDR-MSG-8: the rendering of a body carries no component")
        void rendersNothing() {
            assertEquals("MessageBody[]", body().toString(), "no subject, text or link");
        }

        @Test
        @DisplayName("a null subject or text is refused with a NullPointerException")
        void refusesNullComponents() {
            var link = link();
            String none = nothing();

            assertAll("each required component",
                    () -> assertThrows(NullPointerException.class, () -> new MessageBody(none, "text", link),
                            "subject"),
                    () -> assertThrows(NullPointerException.class, () -> new MessageBody("subject", none, link),
                            "text"));
        }
    }

    @Nested
    @DisplayName("Delivery (GDR-MSG-3)")
    class Deliveries {

        @Test
        @DisplayName("GDR-MSG-3: an internal delivery is of the type INTERNAL and renders its type only")
        void internalDelivery() {
            var caller = sender();
            var attestation = Attestation.empty();
            var body = body();

            Delivery delivery = new Delivery.Internal(caller, attestation, pseudonym(), pseudonym(), body, LINK);

            assertAll("the delivery",
                    () -> assertEquals(CommunicationType.INTERNAL, delivery.type(), "the type"),
                    () -> assertSame(body, delivery.body(), "the body"),
                    () -> assertEquals(LINK, delivery.link(), "the link"),
                    () -> assertEquals("Internal[type=internal]", delivery.toString(), "the rendering"));
        }

        @Test
        @DisplayName("GDR-MSG-8: an external delivery renders its type only, never the address")
        void externalDelivery() {
            String address = address();

            var delivery = new Delivery.External(pseudonym(), pseudonym(), CommunicationType.EMAIL, address, body(),
                    LINK);

            assertAll("the delivery",
                    () -> assertEquals(address, delivery.address(), "the address"),
                    () -> assertEquals("External[type=email]", delivery.toString(), "the rendering"));
        }

        @Test
        @DisplayName("GDR-MSG-3: an external delivery of the type INTERNAL is refused")
        void externalDeliveryIsNeverInternal() {
            String sender = pseudonym();
            String recipient = pseudonym();
            String address = address();
            var body = body();

            var thrown = assertThrows(IllegalArgumentException.class, () -> new Delivery.External(sender, recipient,
                    CommunicationType.INTERNAL, address, body, LINK));

            assertEquals("an internal delivery is no external one", thrown.getMessage(), "the rule");
        }

        @Test
        @DisplayName("a null component of a delivery is refused with a NullPointerException")
        void refusesNullComponents() {
            var caller = sender();
            var attestation = Attestation.empty();
            var body = body();
            String sender = pseudonym();
            String recipient = pseudonym();
            String address = address();
            var type = CommunicationType.EMAIL;
            Caller noCaller = nothing();
            Attestation noAttestation = nothing();
            String none = nothing();
            CommunicationType noType = nothing();
            MessageBody noBody = nothing();
            URI noLink = nothing();

            assertAll("each component",
                    () -> assertThrows(NullPointerException.class, () -> new Delivery.Internal(noCaller, attestation,
                            sender, recipient, body, LINK), "caller"),
                    () -> assertThrows(NullPointerException.class, () -> new Delivery.Internal(caller, noAttestation,
                            sender, recipient, body, LINK), "attestation"),
                    () -> assertThrows(NullPointerException.class, () -> new Delivery.Internal(caller, attestation,
                            none, recipient, body, LINK), "sender of an internal delivery"),
                    () -> assertThrows(NullPointerException.class, () -> new Delivery.Internal(caller, attestation,
                            sender, none, body, LINK), "recipient of an internal delivery"),
                    () -> assertThrows(NullPointerException.class, () -> new Delivery.Internal(caller, attestation,
                            sender, recipient, noBody, LINK), "body of an internal delivery"),
                    () -> assertThrows(NullPointerException.class, () -> new Delivery.Internal(caller, attestation,
                            sender, recipient, body, noLink), "link of an internal delivery"),
                    () -> assertThrows(NullPointerException.class, () -> new Delivery.External(none, recipient,
                            type, address, body, LINK), "sender"),
                    () -> assertThrows(NullPointerException.class, () -> new Delivery.External(sender, none, type,
                            address, body, LINK), "recipient"),
                    () -> assertThrows(NullPointerException.class, () -> new Delivery.External(sender, recipient,
                            noType, address, body, LINK), "type"),
                    () -> assertThrows(NullPointerException.class, () -> new Delivery.External(sender, recipient, type,
                            none, body, LINK), "address"),
                    () -> assertThrows(NullPointerException.class, () -> new Delivery.External(sender, recipient, type,
                            address, noBody, LINK), "body"),
                    () -> assertThrows(NullPointerException.class, () -> new Delivery.External(sender, recipient, type,
                            address, body, noLink), "link"));
        }
    }

    /** A {@code null} typed as a non-null value, without a cast. */
    private static <T> @Nullable T nothing() {
        return null;
    }
}
