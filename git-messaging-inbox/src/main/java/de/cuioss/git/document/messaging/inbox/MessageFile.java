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
import de.cuioss.git.document.messaging.MessageBody;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreResult;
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
    private static final String REPOSITORY = "repository";
    private static final String KIND = "kind";
    private static final String ID = "id";
    private static final String FRAGMENT = "fragment";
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
              document:
                type: object
                properties:
                  repository: { type: string }
                  kind: { type: string }
                  id: { type: string }
                  fragment: { type: string }
              link: { type: string }
              received: { type: string }
              done: { type: string }
            """;

    private static final YamlDocumentCodec CODEC = new YamlDocumentCodec(Objects.requireNonNull(
            FormSchema.parse("message.schema.yaml", SCHEMA.getBytes(StandardCharsets.UTF_8)).value(),
            "the schema of a message file"));

    private MessageFile() {
        // static members only
    }

    /** The repository-relative path of the message file of a key. */
    static String path(DocumentKey key) {
        return key.collection().name() + "/" + key.id() + SUFFIX;
    }

    /**
     * Tells whether a body can be written: a text with an unpaired surrogate has no UTF-8 form, so the codec refuses
     * it.
     */
    static boolean isWritable(MessageBody body) {
        DocumentLink document = body.link();
        String fragment = document == null || document.fragment() == null ? "" : document.fragment();
        return StandardCharsets.UTF_8.newEncoder().canEncode(body.subject() + '\n' + body.text() + '\n' + fragment);
    }

    /** Tells whether the texts of a message are within {@link #MAX_LENGTH}. */
    static boolean isWithinBound(MessageBody body, URI link) {
        DocumentLink document = body.link();
        String fragment = document == null || document.fragment() == null ? "" : document.fragment();
        return body.subject().length() + body.text().length() <= MAX_LENGTH && fragment.length() <= MAX_LENGTH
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
        Map<String, @Nullable Object> target = new LinkedHashMap<>();
        target.put(REPOSITORY, document.alias());
        target.put(KIND, document.kind());
        target.put(ID, document.id());
        if (document.fragment() != null) {
            target.put(FRAGMENT, document.fragment());
        }
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put(SUBJECT, message.body().subject());
        data.put(TEXT, message.body().text());
        data.put(SENDER, message.sender());
        data.put(DOCUMENT, target);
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
        StoreResult<Map<String, @Nullable Object>> decoded = CODEC.decode(content);
        if (!decoded.isOk()) {
            return Optional.empty();
        }
        Map<String, @Nullable Object> data = Objects.requireNonNull(decoded.value(), "a success carries its value");
        if (!(data.get(DOCUMENT) instanceof Map<?, ?> target)) {
            return Optional.empty();
        }
        try {
            DocumentLink document = new DocumentLink(text(target, REPOSITORY), text(target, KIND), text(target, ID),
                    target.containsKey(FRAGMENT) ? text(target, FRAGMENT) : null);
            MessageBody body = new MessageBody(text(data, SUBJECT), text(data, TEXT), document);
            URI link = new URI(text(data, LINK));
            if (!isWithinBound(body, link)) {
                return Optional.empty();
            }
            return Optional.of(new InboxMessage(key.readableKey().orElseThrow(), Inbox.messageId(key), blobId(content),
                    text(data, SENDER), body, link,
                    Instant.parse(text(data, RECEIVED)),
                    data.containsKey(DONE) ? Instant.parse(text(data, DONE)) : null));
        } catch (IllegalArgumentException | URISyntaxException | DateTimeParseException _) {
            // a key that holds no text, a link that breaks its form or an instant that is none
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
