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
package de.cuioss.git.document.store;

import java.util.Objects;

/**
 * The message of a save commit as the caller gave it, with the checked trailers of the caller's attestation: composed
 * into the commit message once the save knows its target, before anything is read from the clone. A message with a
 * line that starts with {@code ---} is refused ({@link IdentityTrailers#checkMessage}); a blank one is replaced by
 * {@link #defaultSubject}; a finalize subject, of whichever document and onto whichever branch, is reserved for a
 * finalize ({@value #FINALIZE_SUBJECT}); the trailers follow the subject ({@link IdentityTrailers#append}).
 *
 * @param identity the checked trailers of the caller's attestation, whether it was marked as verified and the
 *                 trailer of the operation it names
 * @param message  the commit message, before the trailers
 */
record SaveMessage(IdentityTrailers.Checked identity, String message) {

    /** The detail of a save whose message carries the subject of a finalize. */
    static final String FINALIZE_SUBJECT = "message: finalize subject";

    /**
     * Checks the components.
     *
     * @param identity the checked trailers
     * @param message  the message
     * @throws NullPointerException if a component is {@code null}
     */
    SaveMessage {
        Objects.requireNonNull(identity, "identity");
        Objects.requireNonNull(message, "message");
    }

    /**
     * Composes the commit message of a save: the checked message, or the default subject for a blank one, followed by
     * the trailers.
     *
     * @param pseudonym the pseudonym of the author, written as the trailer {@code Actor}
     * @param key       the document or entry
     * @return {@link StoreOutcome#OK} with the commit message; {@link StoreOutcome#MALFORMED} for a line that starts
     *         with {@code ---} (detail {@value IdentityTrailers#MESSAGE_DIVIDER}) or a finalize subject (detail
     *         {@value #FINALIZE_SUBJECT}), never with the message; or the refusal of {@link IdentityTrailers#append}
     */
    StoreResult<String> compose(String pseudonym, DocumentKey key) {
        var checked = IdentityTrailers.checkMessage(message);
        if (!checked.isOk()) {
            return checked;
        }
        String subject = message.isBlank() ? defaultSubject(key) : message;
        if (isReservedSubject(key, subject)) {
            return StoreResult.of(StoreOutcome.MALFORMED, FINALIZE_SUBJECT);
        }
        return IdentityTrailers.append(subject, pseudonym, identity);
    }

    /**
     * Whether a save message is reserved for a finalize: a first paragraph with the form of a finalize subject of any
     * document, or the finalize subject of the save's own document, onto whichever branch. The first version commit of
     * a repository without {@code main} has a working branch as its only parent, so the commits of that branch lie on
     * the first-parent chain of {@code main} from then on: a save onto a working branch is refused as one onto
     * {@code main} is.
     */
    private static boolean isReservedSubject(DocumentKey key, String message) {
        return DocumentFinalization.isAnyFinalizeSubject(message)
                || DocumentFinalization.isFinalizeSubject(key, message);
    }

    /**
     * The subject of a save whose caller gave a blank message, {@code Save <collection>/<id>}, so the identity trailers
     * stay the last paragraph and never become the subject.
     *
     * @param key the document or entry
     * @return the subject
     */
    static String defaultSubject(DocumentKey key) {
        return "Save " + key.collection().name() + "/" + key.id();
    }
}
