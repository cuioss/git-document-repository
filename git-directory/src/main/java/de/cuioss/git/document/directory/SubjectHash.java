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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.regex.Pattern;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;

/**
 * The subject hash of a person entry (GDR-DIR-2): the SHA-256 over the UTF-8 bytes of the authority, a line feed and
 * the subject, as 64 lowercase hex digits.
 * <p>
 * An authority that contains a line feed is refused, so that the first line feed separates the two and distinct pairs
 * never give the same input; the subject may contain one. An authority or a subject that contains an unpaired surrogate
 * is refused too, since UTF-8 encoding would replace it with {@code ?} and give two different texts one input. No
 * detail names the authority or the subject (GDR-NFR-3).
 */
final class SubjectHash {

    /** The detail of an authority that contains a line feed. */
    static final String AUTHORITY_WITH_LINE_FEED = "authority: contains a line feed";

    /** The detail of an authority that contains an unpaired surrogate. */
    static final String AUTHORITY_WITH_UNPAIRED_SURROGATE = "authority: contains an unpaired surrogate";

    /** The detail of a subject that contains an unpaired surrogate. */
    static final String SUBJECT_WITH_UNPAIRED_SURROGATE = "subject: contains an unpaired surrogate";

    /** The form of a subject hash: 64 lowercase hex digits. */
    static final Pattern FORM = Pattern.compile("[0-9a-f]{64}");

    private static final String ALGORITHM = "SHA-256";

    private SubjectHash() {
    }

    /**
     * Computes the subject hash of an authority and a subject.
     *
     * @param authority the authority, without a line feed
     * @param subject   the subject within that authority
     * @return {@link StoreOutcome#OK} with the hash, or {@link StoreOutcome#MALFORMED} with the detail
     *         {@value #AUTHORITY_WITH_LINE_FEED}, {@value #AUTHORITY_WITH_UNPAIRED_SURROGATE} or
     *         {@value #SUBJECT_WITH_UNPAIRED_SURROGATE}
     * @throws NullPointerException if an argument is {@code null}
     */
    static StoreResult<String> of(String authority, String subject) {
        Objects.requireNonNull(authority, "authority");
        Objects.requireNonNull(subject, "subject");
        if (authority.indexOf('\n') >= 0) {
            return StoreResult.of(StoreOutcome.MALFORMED, AUTHORITY_WITH_LINE_FEED);
        }
        if (hasUnpairedSurrogate(authority)) {
            return StoreResult.of(StoreOutcome.MALFORMED, AUTHORITY_WITH_UNPAIRED_SURROGATE);
        }
        if (hasUnpairedSurrogate(subject)) {
            return StoreResult.of(StoreOutcome.MALFORMED, SUBJECT_WITH_UNPAIRED_SURROGATE);
        }
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance(ALGORITHM);
        } catch (NoSuchAlgorithmException e) {
            // every Java platform implements SHA-256 (MessageDigest, "Every implementation of the Java platform is
            // required to support SHA-256")
            throw new IllegalStateException(ALGORITHM + " is not available", e);
        }
        byte[] hash = digest.digest((authority + "\n" + subject).getBytes(StandardCharsets.UTF_8));
        return StoreResult.ok(HexFormat.of().formatHex(hash));
    }

    /** Whether a text holds a surrogate that is no part of a valid pair; {@code codePoints()} yields it as itself. */
    private static boolean hasUnpairedSurrogate(String text) {
        return text.codePoints().anyMatch(point -> point >= Character.MIN_SURROGATE
                && point <= Character.MAX_SURROGATE);
    }
}
