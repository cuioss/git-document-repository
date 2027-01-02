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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;


import org.jspecify.annotations.Nullable;

/**
 * Composes the identity trailers of a save or version commit (GDR-STORE-13): the caller's message, its trailing line
 * breaks stripped, a blank line, and the trailers
 *
 * <pre>
 * Actor: &lt;pseudonym&gt;
 * Transition: &lt;id&gt;                       (only for an attestation that names an operation; or {@code Stage})
 * &lt;the trailers of the attestation, verbatim and in their order&gt;
 * Identity-Verification: performed     (only for an attestation marked as verified)
 * Source-Commit: &lt;full id&gt;              (only for a version commit: the finalized source commit)
 * </pre>
 *
 * in the trailer form of {@code git interpret-trailers} ({@code <key>: <value>}, one per line, after a blank line).
 * <p>
 * It also holds the syntax check of an {@link Attestation}, shared by {@link Attestation#of(Trailer...)} and by every
 * save and finalize ({@link #read}): a key consists of ASCII letters, digits and {@code -}, the form of a trailer key
 * that the manual of {@code git interpret-trailers} of Git 2.56.1 states ("The key consists of ASCII alphanumeric
 * characters and hyphens"), of at most {@value #MAX_KEY_LENGTH} characters; a value is on one line, without a control
 * character, without U+2028 or U+2029 and without the bidirectional formatting characters U+202A to U+202E, of at
 * most {@value #MAX_VALUE_LENGTH} characters; there are at most {@value #MAX_TRAILERS} trailers, a bound tested before
 * the list is copied; no key occurs twice and none is reserved ({@value #ACTOR}, {@value #TRANSITION}, {@value #STAGE},
 * {@value #IDENTITY_VERIFICATION}, {@value #SOURCE_COMMIT}), each compared without regard to case. The trailer of an
 * operation ({@link Attestation#operation(Attestation, Trailer)}) carries one of the keys {@value #TRANSITION} and
 * {@value #STAGE}, spelled so, and a value that is not blank and keeps the rules of a value. A caller's commit message
 * has no line that starts with {@code ---}, no control character but line breaks and tabs, no scissors line of Git and
 * no line in the form of a reserved trailer ({@link #checkMessage}). Every detail names the position and the rule,
 * never a key, a value or a message (GDR-NFR-3).
 */
final class IdentityTrailers {

    /** The key of the pseudonym trailer. */
    static final String ACTOR = "Actor";

    /** The key of the trailer that names the transition of a workflow a commit belongs to. */
    static final String TRANSITION = Attestation.TRANSITION;

    /** The key of the trailer that names the stage operation a commit belongs to. */
    static final String STAGE = Attestation.STAGE;

    /** The key of the trailer that records that the caller of the store states a verification ran. */
    static final String IDENTITY_VERIFICATION = "Identity-Verification";

    /** The value of the trailer {@value #IDENTITY_VERIFICATION}. */
    static final String PERFORMED = "performed";

    /** The largest number of trailers of an attestation. */
    static final int MAX_TRAILERS = 32;

    /** The longest key of a trailer of an attestation. */
    static final int MAX_KEY_LENGTH = 64;

    /** The longest value of a trailer of an attestation. */
    static final int MAX_VALUE_LENGTH = 1024;

    /** The prefix of every detail about an attestation. */
    static final String DETAIL = "attestation: ";

    /**
     * The key of the trailer of a version commit that names the full id of the finalized source commit: the commit of
     * the working or collection branch whose state the version holds.
     */
    static final String SOURCE_COMMIT = "Source-Commit";

    /**
     * The detail of a caller's commit message with a line that starts with {@code ---}; it names the rule, never the
     * message.
     */
    static final String MESSAGE_DIVIDER = "message: a line starts with ---";

    /** The detail of a caller's commit message with a control character other than a line break and a tab. */
    static final String MESSAGE_CONTROL = "message: a control character";

    /** The detail of a caller's commit message with the scissors line of Git. */
    static final String MESSAGE_SCISSORS = "message: a scissors line";

    /** The detail of a caller's commit message with a line in the form of a trailer the store reserves. */
    static final String MESSAGE_RESERVED = "message: a line has the form of a reserved trailer";

    /** The start of a line that {@code git interpret-trailers} reads as the end of the message, {@code ---}. */
    private static final String DIVIDER = "---";

    /**
     * The cut line of Git 2.56.1 ({@code wt-status.c}, {@code cut_line}), which {@code git commit --cleanup=scissors}
     * writes behind the comment character; Git reads nothing from that line on, the trailers included.
     */
    private static final String SCISSORS = "------------------------ >8 ------------------------";

    /** The ends of the lines of a message, for Git and for a reader that follows Unicode. */
    private static final Pattern LINE_ENDS = Pattern.compile("\\r\\n|[\\r\\n\\u2028\\u2029]");

    /** U+2028 LINE SEPARATOR, which ends a line for a reader that follows Unicode. */
    private static final char LINE_SEPARATOR = 0x2028;

    /** U+2029 PARAGRAPH SEPARATOR, which ends a line for a reader that follows Unicode. */
    private static final char PARAGRAPH_SEPARATOR = 0x2029;

    /** U+202A LEFT-TO-RIGHT EMBEDDING, the first of the bidirectional formatting characters refused in a value. */
    private static final char BIDI_FIRST = 0x202A;

    /** U+202E RIGHT-TO-LEFT OVERRIDE, the last of the bidirectional formatting characters refused in a value. */
    private static final char BIDI_LAST = 0x202E;

    /** The form of a trailer key: ASCII letters, digits and {@code -}. */
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9-]+");

    /** The reserved keys, lower case. */
    private static final Set<String> RESERVED = Set.of(lowerCase(ACTOR), lowerCase(TRANSITION), lowerCase(STAGE),
            lowerCase(IDENTITY_VERIFICATION), lowerCase(SOURCE_COMMIT));

    /** The keys of the trailer of an operation, as they are spelled. */
    private static final Set<String> OPERATION_KEYS = Set.of(TRANSITION, STAGE);

    /** The prefix of every detail about the trailer of an operation. */
    private static final String OPERATION_DETAIL = DETAIL + "operation: ";

    private IdentityTrailers() {
    }

    /**
     * An attestation whose trailers were checked when it was built, by {@link Attestation#of(Trailer...)}.
     *
     * @param trailers the trailers, immutable
     */
    record Fixed(List<Trailer> trailers) implements Attestation {

        /** The attestation without trailers. */
        static final Fixed EMPTY = new Fixed(List.of());

        /**
         * Copies the trailers immutably.
         *
         * @param trailers the trailers
         * @throws NullPointerException if {@code trailers} or one of them is {@code null}
         */
        Fixed {
            trailers = List.copyOf(trailers);
        }
    }

    /**
     * An attestation marked as verified by {@link Attestation#verified(Attestation)}; the store writes the trailer
     * {@value #IDENTITY_VERIFICATION} after its trailers.
     *
     * @param attestation the marked attestation
     */
    record Verified(Attestation attestation) implements Attestation {

        @Override
        public List<Trailer> trailers() {
            return attestation.trailers();
        }
    }

    /**
     * An attestation that names the operation its commits belong to, by
     * {@link Attestation#operation(Attestation, Trailer)}; the store writes that trailer directly after
     * {@value #ACTOR}.
     *
     * @param attestation the attestation
     * @param operation   the trailer of the operation, checked when a save or finalize reads the attestation
     */
    record Operation(Attestation attestation, Trailer operation) implements Attestation {

        @Override
        public List<Trailer> trailers() {
            return attestation.trailers();
        }
    }

    /**
     * The trailers of an attestation as one save or finalize read and checked them: what every attempt writes.
     *
     * @param trailers  the checked trailers, immutable
     * @param verified  whether the attestation was marked as verified
     * @param operation the checked trailer of the operation the attestation names, or {@code null} for none
     */
    record Checked(List<Trailer> trailers, boolean verified, @Nullable Trailer operation) {

        /**
         * Copies the trailers immutably.
         *
         * @param trailers  the trailers
         * @param verified  whether the attestation was marked
         * @param operation the trailer of the operation, or {@code null}
         * @throws NullPointerException if {@code trailers} or one of them is {@code null}
         */
        Checked {
            trailers = List.copyOf(trailers);
        }
    }

    /**
     * An attestation without the marks {@link Attestation#verified(Attestation)} and
     * {@link Attestation#operation(Attestation, Trailer)} put around it.
     *
     * @param source    the attestation whose trailers are read
     * @param verified  whether a mark as verified was put around it
     * @param operation the trailer of the outermost operation put around it, or {@code null} for none
     */
    private record Unwrapped(Attestation source, boolean verified, @Nullable Trailer operation) {

        /** Takes the marks off an attestation, the outermost operation winning over one inside it. */
        static Unwrapped of(Attestation attestation) {
            Attestation source = attestation;
            boolean verified = false;
            @Nullable Trailer operation = null;
            while (true) {
                switch (source) {
                    case Verified(Attestation marked) -> {
                        verified = true;
                        source = marked;
                    }
                    case Operation(Attestation marked, Trailer named) -> {
                        operation = operation == null ? named : operation;
                        source = marked;
                    }
                    default -> {
                        return new Unwrapped(source, verified, operation);
                    }
                }
            }
        }
    }

    /**
     * Reads the trailers of an attestation once and checks them: their syntax and the presence of every required key.
     * An exception that {@link Attestation#trailers()} throws is not caught: it propagates unchanged to the caller of
     * the save or finalize, before anything is written.
     *
     * @param attestation the attestation of the call
     * @param required    the keys every save and version commit must carry ({@code commit.required-trailers})
     * @return {@link StoreOutcome#OK} with the checked trailers;
     *         {@link StoreOutcome#MALFORMED} with the detail of {@link #check}, {@code attestation: no trailers} when
     *         {@code trailers()} returned {@code null}, {@code attestation: required trailer <n>: missing} naming
     *         the position in {@code commit.required-trailers} of a key the attestation lacks, or
     *         {@code attestation: operation: <rule>} for the trailer of an operation, the rule one of
     *         {@code key no operation key}, {@code value blank}, {@code value not on one line},
     *         {@code value control character} and {@code value too long}; never a key or a value
     * @throws NullPointerException if an argument is {@code null}
     */
    static StoreResult<Checked> read(Attestation attestation, List<String> required) {
        Objects.requireNonNull(attestation, "attestation");
        Objects.requireNonNull(required, "required");
        Unwrapped unwrapped = Unwrapped.of(attestation);
        @Nullable Trailer operation = unwrapped.operation();
        @Nullable String operationRule = operation == null ? null : violatedByOperation(operation);
        if (operationRule != null) {
            return StoreResult.of(StoreOutcome.MALFORMED, OPERATION_DETAIL + operationRule);
        }
        @Nullable List<Trailer> trailers = unwrapped.source().trailers();
        if (trailers == null) { // NOSONAR java:S2583 - an application attestation may return null against its contract
            return StoreResult.of(StoreOutcome.MALFORMED, DETAIL + "no trailers");
        }
        var checked = check(trailers);
        if (!checked.isOk()) {
            return StoreResult.of(StoreOutcome.MALFORMED, Objects.requireNonNull(checked.detail()));
        }
        List<Trailer> snapshot = Objects.requireNonNull(checked.value());
        Set<String> present = new HashSet<>();
        snapshot.forEach(trailer -> present.add(lowerCase(trailer.key())));
        for (int index = 0; index < required.size(); index++) {
            if (!present.contains(lowerCase(required.get(index)))) {
                return StoreResult.of(StoreOutcome.MALFORMED,
                        DETAIL + "required trailer " + (index + 1) + ": missing");
            }
        }
        return StoreResult.ok(new Checked(snapshot, unwrapped.verified(), operation));
    }

    /**
     * Checks the syntax of the trailers of an attestation. The list is copied once before the check, and the result
     * holds exactly the entries of that copy, so a list the caller changes afterwards cannot put an unchecked entry
     * into a commit.
     *
     * @param trailers the trailers, as the attestation returned them; a {@code null} element is reported as
     *                 {@code missing}
     * @return {@link StoreOutcome#OK} with an immutable copy of the checked entries; {@link StoreOutcome#MALFORMED}
     *         with the detail {@code attestation: more than 32 trailers} or {@code attestation: trailer <n>: <rule>},
     *         the rule one of
     *         {@code missing}, {@code key invalid}, {@code key too long}, {@code key reserved}, {@code key repeated},
     *         {@code value not on one line}, {@code value control character} and {@code value too long}; never a key
     *         or a value
     * @throws NullPointerException if {@code trailers} is {@code null}
     */
    static StoreResult<List<Trailer>> check(List<Trailer> trailers) {
        Objects.requireNonNull(trailers, "trailers");
        // the caller's list may change after it was read: validate a private copy and return that same copy, so no
        // entry that was not checked reaches the commit; ArrayList keeps a null entry for the rule "missing"
        // the bound is tested before the copy, so an oversized list is never copied; the copy is tested again because
        // the caller's list may have grown in between
        if (trailers.size() > MAX_TRAILERS) {
            return StoreResult.of(StoreOutcome.MALFORMED, DETAIL + "more than " + MAX_TRAILERS + " trailers");
        }
        List<@Nullable Trailer> copy = new ArrayList<>(trailers);
        if (copy.size() > MAX_TRAILERS) {
            return StoreResult.of(StoreOutcome.MALFORMED, DETAIL + "more than " + MAX_TRAILERS + " trailers");
        }
        Set<String> seen = new HashSet<>();
        List<Trailer> validated = new ArrayList<>(copy.size());
        for (int index = 0; index < copy.size(); index++) {
            @Nullable Trailer trailer = copy.get(index);
            @Nullable String rule = trailer == null ? "missing" : violated(trailer, seen);
            if (rule != null) {
                return StoreResult.of(StoreOutcome.MALFORMED, DETAIL + "trailer " + (index + 1) + ": " + rule);
            }
            validated.add(trailer);
        }
        return StoreResult.ok(List.copyOf(validated));
    }

    /** The first rule the trailer violates, or {@code null}; records its key among the seen ones. */
    private static @Nullable String violated(Trailer trailer, Set<String> seen) {
        String key = trailer.key();
        if (!isKey(key)) {
            return "key invalid";
        }
        if (key.length() > MAX_KEY_LENGTH) {
            return "key too long";
        }
        if (isReserved(key)) {
            return "key reserved";
        }
        if (!seen.add(lowerCase(key))) {
            return "key repeated";
        }
        return violatedByValue(trailer.value());
    }

    /** The first rule the value of a trailer violates, or {@code null}. */
    private static @Nullable String violatedByValue(String value) {
        if (value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0 || value.indexOf(LINE_SEPARATOR) >= 0
                || value.indexOf(PARAGRAPH_SEPARATOR) >= 0) {
            return "value not on one line";
        }
        if (value.chars().anyMatch(c -> Character.isISOControl(c) || c >= BIDI_FIRST && c <= BIDI_LAST)) {
            return "value control character";
        }
        if (value.length() > MAX_VALUE_LENGTH) {
            return "value too long";
        }
        return null;
    }

    /**
     * The first rule the trailer of an operation violates, or {@code null}: its key is {@value #TRANSITION} or
     * {@value #STAGE}, spelled so, and its value is not blank and keeps the rules of a value.
     */
    private static @Nullable String violatedByOperation(Trailer operation) {
        if (!OPERATION_KEYS.contains(operation.key())) {
            return "key no operation key";
        }
        if (operation.value().isBlank()) {
            return "value blank";
        }
        return violatedByValue(operation.value());
    }

    /**
     * Whether a text has the form of a trailer key: ASCII letters, digits and {@code -}, not empty.
     *
     * @param key the text
     * @return whether it is a key
     */
    static boolean isKey(String key) {
        return KEY.matcher(key).matches();
    }

    /**
     * Whether a key is reserved for the store ({@value #ACTOR}, {@value #TRANSITION}, {@value #STAGE},
     * {@value #IDENTITY_VERIFICATION}, {@value #SOURCE_COMMIT}), without regard to case.
     *
     * @param key the key
     * @return whether it is reserved
     */
    static boolean isReserved(String key) {
        return RESERVED.contains(lowerCase(key));
    }

    /**
     * Appends the identity trailers to the message of a save commit.
     *
     * @param message   the message of the commit
     * @param pseudonym the pseudonym of the author, of the form {@code [A-Za-z0-9-]+}
     * @param identity  the checked trailers of the attestation ({@link #read})
     * @return {@link StoreOutcome#OK} with the message and its trailers, or {@link StoreOutcome#MALFORMED} with the
     *         detail {@code pseudonym: invalid} for a pseudonym of another form; the detail never carries it
     * @throws NullPointerException if an argument is {@code null}
     */
    static StoreResult<String> append(String message, String pseudonym, Checked identity) {
        return append(message, pseudonym, identity, null);
    }

    /**
     * Appends the identity trailers to a commit message: {@value #ACTOR}, the trailer of the operation the
     * attestation names, the trailers of the attestation, {@value #IDENTITY_VERIFICATION} for an attestation marked as
     * verified and, for a version commit, the trailer {@value #SOURCE_COMMIT} last.
     *
     * @param message      the message of the commit
     * @param pseudonym    the pseudonym of the author, of the form {@code [A-Za-z0-9-]+}
     * @param identity     the checked trailers of the attestation ({@link #read})
     * @param sourceCommit the full id of the finalized source commit, written as {@value #SOURCE_COMMIT} after every
     *                     other trailer; {@code null} for a save commit, which carries none
     * @return {@link StoreOutcome#OK} with the message and its trailers, or {@link StoreOutcome#MALFORMED} with the
     *         detail {@code pseudonym: invalid} for a pseudonym of another form; the detail never carries it
     * @throws NullPointerException if {@code message}, {@code pseudonym} or {@code identity} is {@code null}
     */
    static StoreResult<String> append(String message, String pseudonym, Checked identity,
            @Nullable String sourceCommit) {
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(pseudonym, "pseudonym");
        Objects.requireNonNull(identity, "identity");
        if (!StoreReferences.isPseudonym(pseudonym)) {
            return StoreResult.of(StoreOutcome.MALFORMED, StoreReferences.INVALID_PSEUDONYM);
        }
        var composed = new StringBuilder(withoutTrailingLineBreaks(message)).append("\n\n");
        trailer(composed, ACTOR, pseudonym);
        @Nullable Trailer operation = identity.operation();
        if (operation != null) {
            trailer(composed, operation.key(), operation.value());
        }
        identity.trailers().forEach(trailer -> trailer(composed, trailer.key(), trailer.value()));
        if (identity.verified()) {
            trailer(composed, IDENTITY_VERIFICATION, PERFORMED);
        }
        if (sourceCommit != null) {
            trailer(composed, SOURCE_COMMIT, sourceCommit);
        }
        return StoreResult.ok(composed.toString());
    }

    /**
     * Checks that a caller's commit message neither hides nor imitates the trailers the store appends:
     * <ul>
     * <li>it holds no control character ({@link Character#isISOControl(char)}) but line breaks and tabs: Git ends a
     * message at a NUL character;</li>
     * <li>no line of it starts with {@code ---}, which {@code git interpret-trailers} reads as the end of the
     * message;</li>
     * <li>no line of it holds the scissors line of Git ({@code ------------------------ >8 ------------------------}),
     * behind whichever comment character: Git reads nothing from that line on;</li>
     * <li>no line of it has the form of a trailer the store reserves ({@link #isReserved}): the key in any case, white
     * space or none, and a colon.</li>
     * </ul>
     * A line ends at a line feed, a carriage return, U+2028 or U+2029. The message the store composes for a version
     * commit is not checked.
     *
     * @param message the caller's commit message
     * @return {@link StoreOutcome#OK} with the message, or {@link StoreOutcome#MALFORMED} with the detail
     *         {@value #MESSAGE_CONTROL}, {@value #MESSAGE_DIVIDER}, {@value #MESSAGE_SCISSORS} or
     *         {@value #MESSAGE_RESERVED}; the detail never carries the message
     * @throws NullPointerException if {@code message} is {@code null}
     */
    static StoreResult<String> checkMessage(String message) {
        Objects.requireNonNull(message, "message");
        if (message.chars().anyMatch(IdentityTrailers::isRefusedControl)) {
            return StoreResult.of(StoreOutcome.MALFORMED, MESSAGE_CONTROL);
        }
        for (String line : LINE_ENDS.split(message, -1)) {
            if (line.startsWith(DIVIDER)) {
                return StoreResult.of(StoreOutcome.MALFORMED, MESSAGE_DIVIDER);
            }
            if (line.contains(SCISSORS)) {
                return StoreResult.of(StoreOutcome.MALFORMED, MESSAGE_SCISSORS);
            }
            if (isReservedLine(line)) {
                return StoreResult.of(StoreOutcome.MALFORMED, MESSAGE_RESERVED);
            }
        }
        return StoreResult.ok(message);
    }

    /** Whether a character of a message is a control character other than a line break and a tab. */
    private static boolean isRefusedControl(int character) {
        return Character.isISOControl(character) && character != '\n' && character != '\r' && character != '\t';
    }

    /**
     * Whether a line has the form of a reserved trailer as Git 2.56.1 reads one ({@code trailer.c},
     * {@code find_separator}): the key at the start of the line, then spaces and tabs or none, then the colon.
     */
    private static boolean isReservedLine(String line) {
        int end = line.indexOf(':');
        while (end > 0 && (line.charAt(end - 1) == ' ' || line.charAt(end - 1) == '\t')) {
            end--;
        }
        return end > 0 && isReserved(line.substring(0, end));
    }

    /** The message without its trailing carriage returns and line feeds, in one pass from the end. */
    private static String withoutTrailingLineBreaks(String message) {
        int end = message.length();
        while (end > 0 && (message.charAt(end - 1) == '\n' || message.charAt(end - 1) == '\r')) {
            end--;
        }
        return message.substring(0, end);
    }

    private static void trailer(StringBuilder composed, String key, String value) {
        composed.append(key).append(": ").append(value).append('\n');
    }

    private static String lowerCase(String key) {
        return key.toLowerCase(Locale.ROOT);
    }
}
