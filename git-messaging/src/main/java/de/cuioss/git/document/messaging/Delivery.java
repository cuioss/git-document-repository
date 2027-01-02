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

import java.net.URI;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;

/**
 * One message for one recipient, as a {@link MessageChannel} receives it (GDR-MSG-3, GDR-MSG-5).
 * <p>
 * A delivery has one of two forms, decided by its type alone:
 * <ul>
 * <li>an {@link Internal} delivery, of the type {@link CommunicationType#INTERNAL}: it carries the sender as the
 * {@link Caller} the application authenticated and the {@link Attestation} of the send, which the local inbox needs
 * for its signed save;</li>
 * <li>an {@link External} delivery, of every other type: it carries the sender's pseudonym only, and the address of
 * the recipient.</li>
 * </ul>
 * Of the sender and the recipient a channel receives their pseudonyms, never a name of the person directory
 * (GDR-MSG-8). The address, the subject and the text are personal data: no rendering of a delivery carries them, and a
 * channel keeps them out of its log lines, result details and exception messages.
 *
 * @since 0.1
 */
public sealed interface Delivery permits Delivery.Internal, Delivery.External {

    /**
     * Returns the pseudonym of the sender.
     *
     * @return the pseudonym the person directory resolved the sender to
     */
    String sender();

    /**
     * Returns the pseudonym of the recipient.
     *
     * @return the pseudonym, that of a current member
     */
    String recipient();

    /**
     * Returns the type the delivery is made over: the requested type, or the type of the fallback that reached this
     * channel.
     *
     * @return the type
     */
    CommunicationType type();

    /**
     * Returns the body of the message, checked by the send.
     *
     * @return the body, with its document link
     */
    MessageBody body();

    /**
     * Returns the link to the document, filled from {@code messaging.link-template} (GDR-MSG-4).
     *
     * @return the absolute link
     */
    URI link();

    /**
     * Names the rule a link breaks that no link of a delivery breaks (GDR-MSG-4). {@code messaging.link-template} is
     * held to the same rules, so a channel that keeps messages asks this for a link it reads back.
     * <ul>
     * <li>the link is absolute and hierarchical;</li>
     * <li>its scheme is none that carries a script or a document: {@code javascript}, {@code vbscript},
     * {@code data};</li>
     * <li>with the scheme {@code http} or {@code https} it names a host;</li>
     * <li>it holds no user information.</li>
     * </ul>
     *
     * @param link the link
     * @return the rule, never a part of the link; empty for a link a delivery can have
     * @throws NullPointerException if {@code link} is {@code null}
     */
    static Optional<String> linkRefusal(URI link) {
        return LinkTemplate.refusal(Objects.requireNonNull(link, "link"));
    }

    /**
     * A delivery of the type {@link CommunicationType#INTERNAL}, with the sender's {@link Caller} and the
     * {@link Attestation} of the send.
     * <p>
     * The caller expects the pseudonym the send resolved ({@link Caller#expecting(String)}), so a save the channel makes
     * with it is refused when the directory answers another one meanwhile.
     *
     * @param caller      the sender as the application authenticated it, expecting {@code sender}
     * @param attestation the attestation of the send
     * @param sender      the pseudonym of the sender
     * @param recipient   the pseudonym of the recipient
     * @param body        the body
     * @param link        the filled link to the document
     * @since 0.1
     */
    record Internal(Caller caller, Attestation attestation, String sender, String recipient, MessageBody body,
    URI link) implements Delivery {

        /**
         * Checks that every component is present.
         *
         * @param caller      the caller
         * @param attestation the attestation
         * @param sender      the pseudonym of the sender
         * @param recipient   the pseudonym of the recipient
         * @param body        the body
         * @param link        the link
         * @throws NullPointerException if a component is {@code null}
         */
        public Internal {
            Objects.requireNonNull(caller, "caller");
            Objects.requireNonNull(attestation, "attestation");
            Objects.requireNonNull(sender, "sender");
            Objects.requireNonNull(recipient, "recipient");
            Objects.requireNonNull(body, "body");
            Objects.requireNonNull(link, "link");
        }

        /**
         * Returns the type of an internal delivery.
         *
         * @return {@link CommunicationType#INTERNAL}
         */
        @Override
        public CommunicationType type() {
            return CommunicationType.INTERNAL;
        }

        /**
         * Renders the type only: no pseudonym, attested value, link or part of the body (GDR-MSG-8).
         *
         * @return the rendering
         */
        @Override
        public String toString() {
            return "Internal[type=" + type().id() + "]";
        }
    }

    /**
     * A delivery of a type other than {@link CommunicationType#INTERNAL}, with the sender's pseudonym and the address
     * of the recipient.
     * <p>
     * The address is what the person directory holds, and nothing checked it. The channel validates it for its protocol
     * before use, line breaks included.
     *
     * @param sender    the pseudonym of the sender
     * @param recipient the pseudonym of the recipient
     * @param type      the type the delivery is made over, never {@link CommunicationType#INTERNAL}
     * @param address   the address: the value of the recipient's contact of that type
     * @param body      the body
     * @param link      the filled link to the document
     * @since 0.1
     */
    record External(String sender, String recipient, CommunicationType type, String address, MessageBody body,
    URI link) implements Delivery {

        /**
         * Checks the components.
         *
         * @param sender    the pseudonym of the sender
         * @param recipient the pseudonym of the recipient
         * @param type      the type
         * @param address   the address
         * @param body      the body
         * @param link      the link
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the type is {@link CommunicationType#INTERNAL}
         */
        public External {
            Objects.requireNonNull(sender, "sender");
            Objects.requireNonNull(recipient, "recipient");
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(address, "address");
            Objects.requireNonNull(body, "body");
            Objects.requireNonNull(link, "link");
            if (type.isInternal()) {
                throw new IllegalArgumentException("an internal delivery is no external one");
            }
        }

        /**
         * Renders the type only: no pseudonym, address, link or part of the body (GDR-MSG-8).
         *
         * @return the rendering
         */
        @Override
        public String toString() {
            return "External[type=" + type.id() + "]";
        }
    }
}
