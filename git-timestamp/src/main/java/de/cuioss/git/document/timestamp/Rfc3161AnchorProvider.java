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
package de.cuioss.git.document.timestamp;

import java.net.http.HttpClient;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

import de.cuioss.git.document.store.AnchorProvider;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.jspecify.annotations.Nullable;

/**
 * The anchor provider {@value #PROVIDER_ID} (GDR-TSA-1, GDR-TSA-2): it obtains an RFC 3161 timestamp token for an
 * object id from the configured timestamp authority, and verifies a stored token.
 * <p>
 * An application builds the configured provider with {@link #from(Map)} from the section {@code timestamp} of the same
 * nested configuration map it hands to {@code StoreConfiguration.from}, and passes it to {@code StoreProviders.select}
 * as a candidate anchor provider; {@code anchor.provider = rfc3161} selects it. The instance
 * {@link java.util.ServiceLoader} creates through the public no-argument constructor is unconfigured and never reaches
 * the network: its {@code obtain} answers {@link StoreOutcome#REFUSED} and its {@code verify}
 * {@link StoreOutcome#SIGNATURE_INVALID}, each with the detail {@value #UNCONFIGURED}. An application that hands the
 * loaded providers to {@code select} as well passes the configured instance in place of the loaded one, since two
 * candidates with one id are refused.
 * <p>
 * The provider decides nothing about which commits are anchored and handles no notes or pushes; that is the anchoring
 * engine of {@code git-store}. No result detail, log message or {@link #toString()} carries the URL of the authority,
 * the bearer token of {@code timestamp.credentials} or the body of a reply (GDR-NFR-3).
 *
 * @since 0.1
 */
public final class Rfc3161AnchorProvider implements AnchorProvider {

    /** The id of the provider, the value of {@code anchor.provider} that selects it. */
    public static final String PROVIDER_ID = "rfc3161";

    /** The detail of an unconfigured instance. */
    static final String UNCONFIGURED = "rfc3161: the section timestamp is not configured";

    /** The detail of a token whose nonce differs from the request. */
    static final String NONCE_MISMATCH = "rfc3161: the token's nonce differs from the request";

    /** The detail of a token whose imprint differs from the request. */
    static final String IMPRINT_DIFFERS = "rfc3161: the token's imprint differs from the request";

    /** The detail of an obtained token that does not verify against {@code timestamp.trust}. */
    static final String TOKEN_INVALID = "rfc3161: the authority's token does not verify against timestamp.trust";

    /** The detail of a stored token whose imprint is not that of the subject. */
    static final String IMPRINT_MISMATCH = "rfc3161: the token's imprint is not that of the subject";

    /** The detail of a stored proof larger than {@link TimestampTransport#MAX_REPLY_BYTES}. */
    static final String PROOF_TOO_LARGE = "rfc3161: the proof is larger than the limit";

    private static final CuiLogger LOGGER = new CuiLogger(Rfc3161AnchorProvider.class);

    private final @Nullable TimestampConfiguration configuration;
    private final @Nullable TimestampTransport transport;
    private final SecureRandom random;

    /**
     * Creates the unconfigured instance {@link java.util.ServiceLoader} needs: it never reaches the network, refuses
     * every {@code obtain} and reports every proof as an invalid signature, each with the detail
     * {@value #UNCONFIGURED}. Use {@link #from(Map)} for a configured provider.
     */
    public Rfc3161AnchorProvider() {
        this.configuration = null;
        this.transport = null;
        this.random = new SecureRandom();
    }

    /**
     * Creates a configured provider.
     *
     * @param configuration the section {@code timestamp}
     * @param transport     the transport to the authority of the configuration
     * @param random        the source of the nonces
     */
    Rfc3161AnchorProvider(TimestampConfiguration configuration, TimestampTransport transport, SecureRandom random) {
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.transport = Objects.requireNonNull(transport, "transport");
        this.random = Objects.requireNonNull(random, "random");
    }

    /**
     * Builds the configured provider from the section {@code timestamp} of a configuration: {@code timestamp.url}
     * (required, {@code https} without user information), {@code timestamp.trust} (required, a list of paths to PEM
     * files of X.509 certificates of at most 1 MiB each; the file itself must not be a symbolic link) and
     * {@code timestamp.credentials} (optional, a bearer token). Any other key of the section is refused.
     * <p>
     * Every provider built here sends on the one HTTPS client the JVM shares, that of a cui-http 3.2
     * {@code HttpHandler} (the JVM default trust, TLS 1.2 or 1.3, no redirect followed). That client is built by the
     * first request a provider sends, not here: a JVM whose default TLS context cannot be built yields a provider all
     * the same, whose {@link #obtain} answers {@link StoreOutcome#UNAVAILABLE} with
     * {@value TimestampTransport#CLIENT_UNAVAILABLE}.
     *
     * @param configuration the root of the configuration, the nested map also handed to
     *                      {@code StoreConfiguration.from}
     * @return {@link StoreOutcome#OK} with the provider, or {@link StoreOutcome#MALFORMED} with a detail naming the
     *         key, never its value
     * @throws NullPointerException if {@code configuration} is {@code null}
     */
    public static StoreResult<Rfc3161AnchorProvider> from(Map<String, ?> configuration) {
        return build(configuration, section -> new TimestampTransport(section.url(), section.credentials()));
    }

    /**
     * Builds the configured provider on a given HTTP client, for the tests to trust their in-process authority.
     *
     * @param configuration the root of the configuration
     * @param client        the client
     * @return the provider or the refusal of {@link #from(Map)}
     */
    static StoreResult<Rfc3161AnchorProvider> from(Map<String, ?> configuration, HttpClient client) {
        Objects.requireNonNull(client, "client");
        return build(configuration, section -> new TimestampTransport(section.url(), section.credentials(), client));
    }

    /**
     * Builds the configured provider on the client of a given holder, for the tests to stand in for the JVM-wide
     * holder.
     *
     * @param configuration the root of the configuration
     * @param holder        the holder whose client each request takes
     * @return the provider or the refusal of {@link #from(Map)}
     */
    static StoreResult<Rfc3161AnchorProvider> from(Map<String, ?> configuration, SharedHttpClient holder) {
        Objects.requireNonNull(holder, "holder");
        return build(configuration, section -> new TimestampTransport(section.url(), section.credentials(), holder));
    }

    private static StoreResult<Rfc3161AnchorProvider> build(Map<String, ?> configuration,
            Function<TimestampConfiguration, TimestampTransport> transports) {
        var read = TimestampConfiguration.from(configuration);
        TimestampConfiguration section = read.value();
        if (!read.isOk() || section == null) {
            return new StoreResult<>(read.outcome(), null, read.detail());
        }
        return StoreResult.ok(new Rfc3161AnchorProvider(section, transports.apply(section), new SecureRandom()));
    }

    /**
     * Returns the transport of a configured provider, for the tests to observe the client it sends on.
     *
     * @return the transport, or {@code null} for the unconfigured instance
     */
    @Nullable
    TimestampTransport transport() {
        return transport;
    }

    @Override
    public String id() {
        return PROVIDER_ID;
    }

    /**
     * Obtains a timestamp token for the subject from the authority.
     * <p>
     * The request is a {@code TimeStampReq} with the imprint SHA-256 over the object id as lowercase ASCII hex, a
     * random 64-bit nonce and {@code certReq = TRUE}. The commit time and the previous proof are not used: the
     * authority keeps its own time, and {@value #PROVIDER_ID} forms no chain.
     *
     * @param repository the alias of the repository of the subject, for the log record
     * @param subject    the object id of the subject
     * @param commitTime the commit time of the subject, not used
     * @param previous   the previous proof, not used
     * @return {@link StoreOutcome#OK} with the DER encoding of the {@code TimeStampToken};
     *         {@link StoreOutcome#UNAVAILABLE} when the authority cannot be reached, with
     *         {@value TimestampTransport#UNREACHABLE} and the class of the exception where one tells the reason
     *         (a refused connection is a {@code ConnectException}, a failed TLS check an
     *         {@code SSLHandshakeException}), or with
     *         {@value TimestampTransport#CLIENT_UNAVAILABLE} when the shared HTTPS client cannot be built (the JVM
     *         default TLS context is not available, or the builder of the HTTPS client refuses an argument), then
     *         without contacting the authority;
     *         {@link StoreOutcome#REFUSED} for
     *         an error response, another HTTP status than 200, another media type, a reply that cannot be read, a
     *         token whose nonce or imprint differs from the request, a token that does not verify against
     *         {@code timestamp.trust} by the rules of {@link #verify} (with {@value #TOKEN_INVALID}), or an
     *         unconfigured instance
     * @throws NullPointerException if an argument is {@code null}
     */
    @Override
    public StoreResult<byte[]> obtain(String repository, ObjectId subject, Instant commitTime, byte[] previous) {
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(commitTime, "commitTime");
        Objects.requireNonNull(previous, "previous");
        TimestampTransport sender = transport;
        TimestampConfiguration section = configuration;
        if (section == null || sender == null) {
            return StoreResult.of(StoreOutcome.REFUSED, UNCONFIGURED);
        }
        var request = TimeStampRequests.request(subject, random);
        StoreResult<byte[]> reply = sender.post(request.encoded());
        byte[] replyBytes = reply.value();
        if (!reply.isOk() || replyBytes == null) {
            return refusal(repository, subject, reply);
        }
        StoreResult<TimeStampRequests.Token> read = TimeStampRequests.token(replyBytes);
        TimeStampRequests.Token token = read.value();
        if (!read.isOk() || token == null) {
            return refusal(repository, subject, read);
        }
        TimeStampRequests.TstInfo info = token.info();
        byte[] tokenBytes = token.encoded();
        if (!request.nonceMatches(info)) {
            return refusal(repository, subject, StoreResult.of(StoreOutcome.REFUSED, NONCE_MISMATCH));
        }
        if (!request.imprintMatches(info)) {
            return refusal(repository, subject, StoreResult.of(StoreOutcome.REFUSED, IMPRINT_DIFFERS));
        }
        // the anchoring engine of git-store publishes an OK proof without verifying it, and never asks again for a
        // subject that has a proof; a token that would not verify is refused here so the subject stays pending
        if (!TimeStampTokens.verify(tokenBytes, section.trust()).isOk()) {
            return refusal(repository, subject, StoreResult.of(StoreOutcome.REFUSED, TOKEN_INVALID));
        }
        LOGGER.info(GitTimestampLogMessages.INFO.TOKEN_OBTAINED, repository, subject.name(), info.genTime());
        return StoreResult.ok(tokenBytes);
    }

    private static StoreResult<byte[]> refusal(String repository, ObjectId subject, StoreResult<?> result) {
        String detail = Objects.requireNonNull(result.detail());
        if (result.outcome() == StoreOutcome.UNAVAILABLE) {
            LOGGER.warn(GitTimestampLogMessages.WARN.AUTHORITY_UNAVAILABLE, repository, subject.name(), detail);
            return StoreResult.of(StoreOutcome.UNAVAILABLE, detail);
        }
        LOGGER.warn(GitTimestampLogMessages.WARN.AUTHORITY_REFUSED, repository, subject.name(), detail);
        return StoreResult.of(StoreOutcome.REFUSED, detail);
    }

    /**
     * Verifies a stored token of the subject against {@code timestamp.trust} (GDR-TSA-2).
     * <p>
     * The token must be signed by a timestamping certificate with a valid path to {@code timestamp.trust} at the time
     * it states; the rules are those of {@link TimeStampTokens}. Its imprint must then be SHA-256 over the object id as
     * lowercase ASCII hex. {@value #PROVIDER_ID} forms no chain, so the previous proof is ignored and
     * {@link StoreOutcome#CHAIN_BROKEN} is never returned.
     * <p>
     * A proof larger than {@link TimestampTransport#MAX_REPLY_BYTES}, the bound under which every proof was obtained,
     * is refused before it is parsed: the DER reader bounds lengths and nesting, but not the total size or the number
     * of carried certificates, each of which is parsed.
     *
     * @param subject  the object id of the subject
     * @param proof    the stored token, the DER encoding of the {@code TimeStampToken}
     * @param previous the previous proof, not used
     * @return {@link StoreOutcome#OK} with the time the token states; {@link StoreOutcome#IMPRINT_MISMATCH} with
     *         {@value #IMPRINT_MISMATCH} for a valid token about another object or of another hash algorithm;
     *         {@link StoreOutcome#SIGNATURE_INVALID} for a proof larger than the limit (with
     *         {@value #PROOF_TOO_LARGE}), a token that cannot be read, a signature that does not verify, a signer
     *         certificate that is not a timestamping certificate or has no valid path to {@code timestamp.trust}, or
     *         with {@value #UNCONFIGURED} for an unconfigured instance
     * @throws NullPointerException if an argument is {@code null}
     */
    @Override
    public StoreResult<Instant> verify(ObjectId subject, byte[] proof, byte[] previous) {
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(proof, "proof");
        Objects.requireNonNull(previous, "previous");
        TimestampConfiguration section = configuration;
        if (section == null) {
            return StoreResult.of(StoreOutcome.SIGNATURE_INVALID, UNCONFIGURED);
        }
        if (proof.length > TimestampTransport.MAX_REPLY_BYTES) {
            return rejected(subject, StoreOutcome.SIGNATURE_INVALID, PROOF_TOO_LARGE);
        }
        StoreResult<TimeStampRequests.TstInfo> verified = TimeStampTokens.verify(proof, section.trust());
        TimeStampRequests.TstInfo info = verified.value();
        if (!verified.isOk() || info == null) {
            return rejected(subject, StoreOutcome.SIGNATURE_INVALID, Objects.requireNonNull(verified.detail()));
        }
        if (!TimeStampRequests.SHA_256.equals(info.hashAlgorithm())
                || !MessageDigest.isEqual(TimeStampRequests.imprint(subject), info.hashedMessage())) {
            return rejected(subject, StoreOutcome.IMPRINT_MISMATCH, IMPRINT_MISMATCH);
        }
        return StoreResult.ok(info.genTime());
    }

    private static StoreResult<Instant> rejected(ObjectId subject, StoreOutcome outcome, String detail) {
        LOGGER.warn(GitTimestampLogMessages.WARN.PROOF_REJECTED, subject.name(), outcome, detail);
        return StoreResult.of(outcome, detail);
    }

    /**
     * Renders the provider without the URL and the token (GDR-NFR-3).
     *
     * @return {@code Rfc3161AnchorProvider[configured=..., transport=...]}
     */
    @Override
    public String toString() {
        return "Rfc3161AnchorProvider[configured=" + (configuration != null) + ", transport=" + transport + "]";
    }
}
