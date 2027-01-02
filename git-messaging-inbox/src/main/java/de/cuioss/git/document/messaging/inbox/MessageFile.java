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
package de.cuioss.git.document.messaging.inbox;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.forms.FormSchema;
import de.cuioss.git.document.forms.YamlDocumentCodec;
import de.cuioss.git.document.messaging.Delivery;
import de.cuioss.git.document.messaging.MessageBody;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TypedLink;
import de.cuioss.git.document.store.TypedLink.DocumentLink;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectInserter;
import org.jspecify.annotations.Nullable;

/**
 * The file of one message (GDR-INBOX-1): {@code inbox/<recipient>/<ulid>.yaml}, written in the canonical YAML of
 * {@link YamlDocumentCodec}.
 * <p>
 * The recipient and the id are those of the path, so the file does not repeat them. The document is kept in the
 * components of its typed link, beside the link that was filled for the recipient when the message was sent.
 */
final class MessageFile {

    /** The suffix of a message file. */
    static final String SUFFIX = ".yaml";

    /**
     * The most characters of the subject and the text together, of the fragment and of the filled link. With them every
     * file stays below the limit of the codec, also when each character is escaped.
     */
    static final int MAX_LENGTH = 65_536;

    private static final String SUBJECT = "subject";
    private static final String TEXT = "text";
    private static final String SENDER = "sender";
    private static final String DOCUMENT = "document";
    private static final String LINK = "link";
    private static final String RECEIVED = "received";
    private static final String DONE = "done";

    /** The order of the keys; the schema validates nothing, {@link #decode} checks what it reads. */
    private static final String SCHEMA = """
            type: object
            properties:
              subject: { type: string }
              text: { type: string }
              sender: { type: string }
              document: { type: string }
              link: { type: string }
              received: { type: string }
              done: { type: string }
            """;

    private static final YamlDocumentCodec CODEC = new YamlDocumentCodec(Objects.requireNonNull(
            FormSchema.parse("message.schema.yaml", SCHEMA.getBytes(StandardCharsets.UTF_8)).value(),
            "the schema of a message file"));

    /**
     * What a file is read as, the entry the index holds of it.
     *
     * @param message the message, or {@code null} for a file that is none
     * @param unsent  whether the file has the form of a message, but a sender, a subject, a text or a link no send
     *                writes. Any other file that is none cannot be read, and may be a damaged message
     */
    record Held(@Nullable InboxMessage message, boolean unsent) {

        /** A file that cannot be read as a message. */
        static final Held UNREADABLE = new Held(null, false);

        /** A file of the form of a message that no send writes. */
        static final Held FOREIGN = new Held(null, true);

        boolean isNoMessage() {
            return message == null;
        }
    }

    private MessageFile() {
        // static members only
    }

    /** The repository-relative path of the message file of a key. */
    static String path(DocumentKey key) {
        return key.collection().directory() + "/" + key.id() + SUFFIX;
    }

    /**
     * Tells whether a body can be written: a text with an unpaired surrogate has no UTF-8 form, so the codec refuses
     * it.
     */
    static boolean isWritable(MessageBody body) {
        return StandardCharsets.UTF_8.newEncoder().canEncode(body.subject() + '\n' + body.text());
    }

    /**
     * Tells whether a send makes this message: its body breaks no rule of a send and neither does its link, and both are
     * {@linkplain #isWithinBound within the bound}.
     */
    static boolean isSendable(MessageBody body, URI link) {
        return body.refusal().isEmpty() && Delivery.linkRefusal(link).isEmpty() && isWithinBound(body, link);
    }

    /** Tells whether a send can have this sender: a pseudonym within {@link #MAX_LENGTH}. */
    static boolean isSender(String sender) {
        return sender.length() <= MAX_LENGTH && StoreReferences.target(Inbox.COLLECTION, sender).isOk();
    }

    /** Tells whether the texts of a message are within {@link #MAX_LENGTH}. */
    static boolean isWithinBound(MessageBody body, URI link) {
        DocumentLink document = body.link();
        return body.subject().length() + body.text().length() <= MAX_LENGTH
                && (document == null || document.text().length() <= MAX_LENGTH)
                && link.toString().length() <= MAX_LENGTH;
    }

    /**
     * Encodes a message.
     *
     * @param message the message, its blob id left out of account
     * @return the content of its file
     * @throws NullPointerException     if the body holds no document link
     * @throws IllegalArgumentException if the body is not {@linkplain #isWritable writable} or not {@linkplain #isWithinBound
     *                                  within the bound}
     */
    static byte[] encode(InboxMessage message) {
        DocumentLink document = Objects.requireNonNull(message.body().link(), "body: link");
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put(SUBJECT, message.body().subject());
        data.put(TEXT, message.body().text());
        data.put(SENDER, message.sender());
        data.put(DOCUMENT, document.text());
        data.put(LINK, message.link().toString());
        data.put(RECEIVED, message.received().toString());
        if (message.done() != null) {
            data.put(DONE, message.done().toString());
        }
        return CODEC.encode(data);
    }

    /**
     * Decodes the file of a message.
     *
     * @param key     the key of the file, which holds the recipient and the id
     * @param content the content
     * @return the message, or empty for a content that is no message
     */
    static Optional<InboxMessage> decode(DocumentKey key, byte[] content) {
        return Optional.ofNullable(read(key, content).message());
    }

    /**
     * Reads the file of a message like {@link #decode}, and tells a file no send writes from one that cannot be read.
     *
     * @param key     the key of the file, which holds the recipient and the id
     * @param content the content
     * @return what the file is
     */
    static Held read(DocumentKey key, byte[] content) {
        StoreResult<Map<String, @Nullable Object>> decoded = CODEC.decode(content);
        if (!decoded.isOk()) {
            return Held.UNREADABLE;
        }
        Map<String, @Nullable Object> data = Objects.requireNonNull(decoded.value(), "a success carries its value");
        if (!(data.get(DOCUMENT) instanceof String target)
                || !(TypedLink.parse(target).value() instanceof DocumentLink document)) {
            return Held.UNREADABLE;
        }
        try {
            MessageBody body = new MessageBody(text(data, SUBJECT), text(data, TEXT), document);
            String sender = text(data, SENDER);
            String link = text(data, LINK);
            Instant received = Instant.parse(text(data, RECEIVED));
            @Nullable Instant done = data.containsKey(DONE) ? Instant.parse(text(data, DONE)) : null;
            return sendable(sender, body, link).map(uri -> new Held(new InboxMessage(key.readableKey().orElseThrow(),
                    Inbox.messageId(key), blobId(content), sender, body, uri, received, done), false))
                    .orElse(Held.FOREIGN);
        } catch (IllegalArgumentException | DateTimeParseException _) {
            // a key that holds no text or an instant that is none
            return Held.UNREADABLE;
        }
    }

    /**
     * The link of a message a send makes; empty for a sender, a body or a link no send makes, a text that is no URI
     * included.
     */
    private static Optional<URI> sendable(String sender, MessageBody body, String link) {
        if (!isSender(sender)) {
            return Optional.empty();
        }
        try {
            return Optional.of(new URI(link)).filter(target -> isSendable(body, target));
        } catch (URISyntaxException _) {
            return Optional.empty();
        }
    }

    /** The full blob id of a content. */
    static String blobId(byte[] content) {
        try (ObjectInserter.Formatter formatter = new ObjectInserter.Formatter()) {
            return formatter.idFor(Constants.OBJ_BLOB, content).name();
        }
    }

    private static String text(Map<?, ?> data, String key) {
        if (data.get(key) instanceof String text) {
            return text;
        }
        throw new IllegalArgumentException("not a text: " + key);
    }
}
