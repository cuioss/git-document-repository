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

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.store.TypedLink.DocumentLink;
import org.jspecify.annotations.Nullable;

/**
 * The body of a message (GDR-MSG-1): a subject, a plain text and the link to the document the message concerns, and
 * nothing else.
 * <p>
 * The record holds what the application wrote; {@link Messaging#send} checks it and refuses a body that breaks a rule
 * as {@code MALFORMED}, nothing delivered:
 * <ul>
 * <li>the subject is one line: not blank, without a control character and without a line or paragraph
 * separator;</li>
 * <li>the subject and the text together are at most {@value #MAX_BYTES} octets in UTF-8; the link does not count;</li>
 * <li>the link is present (GDR-MSG-4). The pairs after its document are part of the link a channel receives only
 * where the link template holds the placeholder {@code {parts}}.</li>
 * </ul>
 * The text is plain text. The module hands it on unchanged and never interprets it; a channel delivers it as plain text
 * and never as markup.
 * <p>
 * The subject and the text may name a person: what goes into a body is the application's duty. {@link #toString()}
 * renders no component (GDR-MSG-8).
 *
 * @param subject the subject, one line
 * @param text    the plain text, possibly empty
 * @param link    the typed link of the document the message concerns; {@code null} is refused by the send
 * @since 0.1
 */
public record MessageBody(String subject, String text, @Nullable DocumentLink link) {

    /** The largest size of the subject and the text together, in octets of UTF-8: 64 KiB. */
    public static final int MAX_BYTES = 64 * 1024;

    /** The detail of a body without a document link. */
    static final String NO_LINK = "body: no document link";

    /** The detail of a blank subject. */
    static final String SUBJECT_BLANK = "body: subject: blank";

    /** The detail of a subject holding a control character, a line break included, or a line or paragraph separator. */
    static final String SUBJECT_CONTROL = "body: subject: a control character or a line separator";

    /** The detail of a subject and a text above {@value #MAX_BYTES} octets. */
    static final String TOO_LARGE = "body: larger than 64 KiB";

    /**
     * Checks that the subject and the text are present.
     *
     * @param subject the subject
     * @param text    the text
     * @param link    the link, or {@code null}
     * @throws NullPointerException if {@code subject} or {@code text} is {@code null}
     */
    public MessageBody {
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(text, "text");
    }

    /**
     * Names the rule this body breaks. {@link Messaging#send} asks it before it delivers anything, and a channel that
     * keeps messages asks it for a body it reads back: no send has written a body that breaks a rule.
     *
     * @return the detail of the refusal, which names the rule and never a part of the body; empty for a body a send
     *         accepts
     */
    public Optional<String> refusal() {
        if (link == null) {
            return Optional.of(NO_LINK);
        }
        if (subject.isBlank()) {
            return Optional.of(SUBJECT_BLANK);
        }
        if (subject.chars().anyMatch(MessageBody::endsLine)) {
            return Optional.of(SUBJECT_CONTROL);
        }
        // a character is at least one octet, so a longer string is too large without being encoded
        if (subject.length() + (long) text.length() > MAX_BYTES || subject.getBytes(StandardCharsets.UTF_8).length
                + text.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return Optional.of(TOO_LARGE);
        }
        return Optional.empty();
    }

    /** A control character, or the line separator U+2028 or the paragraph separator U+2029. */
    private static boolean endsLine(int character) {
        return Character.isISOControl(character) || character == '\u2028' || character == '\u2029';
    }

    /**
     * Renders no component: neither the subject, the text nor the link (GDR-MSG-8).
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "MessageBody[]";
    }
}
