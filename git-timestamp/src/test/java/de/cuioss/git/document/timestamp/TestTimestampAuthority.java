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

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.cert.CertificateEncodingException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import de.cuioss.http.client.handler.HttpHandler;
import org.jspecify.annotations.Nullable;

/**
 * An in-process RFC 3161 timestamp authority for the tests, on the JDK {@link HttpsServer} (module
 * {@code jdk.httpserver}, part of the JDK) bound to the loopback address, so no test needs network access.
 * <p>
 * It answers a {@code TimeStampReq} with a {@code TimeStampToken}: a CMS {@code SignedData} (RFC 5652) encapsulating a
 * {@code TSTInfo} (RFC 3161, 2.4.2) with the imprint and the nonce of the request, signed by its signer with ECDSA and
 * SHA-256 over signed attributes that carry the content type, the message digest and the ESS
 * {@code signingCertificateV2} (RFC 5035) of the signer; the signer certificate is included when the request asks for
 * it. It records the {@code Authorization} header and the parsed request of every call, and can be scripted to answer
 * otherwise ({@link Answer}), a redirect included. Its {@link #clientHandler(TestCertificates.Issued)} builds the test
 * client through the cui-http {@code HttpHandler}, as production does, with a context that trusts the test CA.
 * <p>
 * Every token is made by the {@link TokenBuilder} ({@link #builder(TestCertificates.Issued, byte[])}), whose overrides
 * let a test break exactly one verification rule: the signed attributes, the digest and signature algorithms, the
 * number of signers, the form of the {@code sid} and the signature function.
 */
final class TestTimestampAuthority implements AutoCloseable {

    /** The object identifier of the attribute {@code contentType} (RFC 5652, 11.1). */
    static final String CONTENT_TYPE = "1.2.840.113549.1.9.3";

    /** The object identifier of the attribute {@code messageDigest} (RFC 5652, 11.2). */
    static final String MESSAGE_DIGEST = "1.2.840.113549.1.9.4";

    /** The object identifier of the attribute {@code signingCertificate} (RFC 2634, 5.4). */
    static final String SIGNING_CERTIFICATE = "1.2.840.113549.1.9.16.2.12";

    /** The object identifier of the attribute {@code signingCertificateV2} (RFC 5035, 3). */
    static final String SIGNING_CERTIFICATE_V2 = "1.2.840.113549.1.9.16.2.47";

    /** The policy the authority states in every token, an arc of the example OID tree. */
    static final String POLICY = "1.2.3.4.1";

    private static final String PATH = "/tsa";

    /** The scripted answers of the authority. */
    enum Answer {
        /** A granted token. */
        GRANT,
        /** A granted token with the status {@code grantedWithMods} (1). */
        GRANT_WITH_MODS,
        /** The status {@code granted} (0), without a token. */
        GRANT_WITHOUT_TOKEN,
        /** A granted token without a nonce. */
        WITHOUT_NONCE,
        /** A granted token whose imprint holds the digest of the request under the algorithm SHA-512. */
        OTHER_HASH_ALGORITHM,
        /** The status {@code rejection} (2), without a token. */
        REJECTION,
        /** A granted token carrying another nonce than the request. */
        WRONG_NONCE,
        /** A granted token carrying the imprint of another message. */
        WRONG_IMPRINT,
        /** A body that is no DER. */
        UNREADABLE,
        /** The HTTP status 500. */
        HTTP_ERROR,
        /** A granted reply with the media type {@code application/octet-stream}. */
        WRONG_CONTENT_TYPE,
        /** A granted token signed by a timestamping certificate of a CA outside {@code timestamp.trust}. */
        UNTRUSTED_SIGNER,
        /** A granted token signed by a certificate of the trusted CA without {@code id-kp-timeStamping}. */
        SIGNER_WITHOUT_TIME_STAMPING,
        /** A granted token whose {@code tsa} names another authority than the signer (RFC 3161, 2.4.2). */
        WRONG_TSA,
        /** The HTTP status 302 with a {@code Location} naming the URL of this authority itself. */
        REDIRECT
    }

    /**
     * A request the authority received.
     *
     * @param authorization the {@code Authorization} header, empty when none was sent
     * @param hashAlgorithm the dotted object identifier of the imprint's hash algorithm
     * @param imprint       the hashed message of the imprint
     * @param nonce         the nonce, or {@code null}
     * @param certReq       the value of {@code certReq}
     */
    record Received(Optional<String> authorization, String hashAlgorithm, byte[] imprint, @Nullable BigInteger nonce,
    boolean certReq) {
    }

    private final HttpsServer server;
    private final TestCertificates.Issued signer;
    private final TestCertificates.Issued untrustedSigner;
    private final TestCertificates.Issued signerWithoutTimeStamping;
    private final AtomicReference<Answer> answer = new AtomicReference<>(Answer.GRANT);
    private final List<Received> received = new CopyOnWriteArrayList<>();
    private final AtomicLong calls = new AtomicLong();
    private final AtomicLong serials = new AtomicLong(1);
    private final SecureRandom random = new SecureRandom();
    private final AtomicReference<byte @Nullable []> raw = new AtomicReference<>();
    private final AtomicBoolean stall = new AtomicBoolean();
    private final CountDownLatch closing = new CountDownLatch(1);
    private final AtomicReference<CountDownLatch> stalledBody = new AtomicReference<>(new CountDownLatch(1));
    private final ExecutorService executor = Executors.newCachedThreadPool();

    /**
     * Starts the authority. Besides the given signer it issues the signers of the scripted answers
     * {@link Answer#UNTRUSTED_SIGNER}, under a CA of its own, and {@link Answer#SIGNER_WITHOUT_TIME_STAMPING}, under
     * the given CA.
     *
     * @param tls    the TLS certificate of the loopback address
     * @param ca     the CA of the TLS certificate, which also issues the signer without the timestamping purpose
     * @param signer the signer of the tokens
     * @throws IOException if the server cannot be bound
     */
    TestTimestampAuthority(TestCertificates.Issued tls, TestCertificates.Issued ca, TestCertificates.Issued signer)
            throws IOException {
        this.signer = Objects.requireNonNull(signer, "signer");
        this.untrustedSigner = TestCertificates.signer(TestCertificates.ca("untrusted ca"), "untrusted tsa", true);
        this.signerWithoutTimeStamping = TestCertificates.signer(ca, "tsa without time stamping", false);
        // 127.0.0.1 itself, not getLoopbackAddress(), which may be ::1: url() and the SAN of the TLS certificate name it
        this.server = HttpsServer.create(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), 0),
                0);
        server.setHttpsConfigurator(new HttpsConfigurator(TestCertificates.serverContext(tls, ca)));
        server.createContext(PATH, this::handle);
        // a stalled answer blocks its handler thread, so each exchange gets one of its own
        server.setExecutor(executor);
        server.start();
    }

    /**
     * Returns the URL of the authority.
     *
     * @return {@code https://127.0.0.1:<port>/tsa}
     */
    URI url() {
        return URI.create("https://127.0.0.1:" + server.getAddress().getPort() + PATH);
    }

    /**
     * Builds the client handler of the tests: the same cui-http {@link HttpHandler} construction as
     * {@link SharedHttpClient}, with a client context that trusts the given CA in place of the JVM default trust. Its
     * {@link HttpHandler#createHttpClient()} is the client the tests hand to the transport; the caller closes the
     * handler.
     *
     * @param ca the CA the client trusts
     * @return the handler
     */
    HttpHandler clientHandler(TestCertificates.Issued ca) {
        return HttpHandler.builder()
                .uri(url())
                .sslContext(TestCertificates.clientContext(ca))
                .verifyHostname(true)
                .connectionTimeoutSeconds(SharedHttpClient.CONNECT_TIMEOUT_SECONDS)
                .build();
    }

    /**
     * Sets the answer of the following requests.
     *
     * @param next the answer
     */
    void answer(Answer next) {
        answer.set(next);
    }

    /**
     * Returns the requests received so far.
     *
     * @return the requests in order
     */
    List<Received> received() {
        return List.copyOf(received);
    }

    /**
     * Returns the number of HTTP exchanges handled so far.
     *
     * @return the number of calls
     */
    long calls() {
        return calls.get();
    }

    /**
     * Answers the following requests with given octets as {@code application/timestamp-reply} and the status 200, in
     * place of the scripted answer.
     *
     * @param body  the octets of the reply
     * @param stalled whether the authority sends the headers and the first octet, then stalls the rest of the body
     *                until it is closed or ten seconds have passed
     */
    void rawReply(byte[] body, boolean stalled) {
        raw.set(body.clone());
        stall.set(stalled);
    }

    /**
     * Waits until a stalled raw reply ({@link #rawReply(byte[], boolean)}) has flushed its first body octet, so the
     * client is reading the body rather than waiting for the connection or the headers.
     *
     * @param timeout the longest wait
     * @return whether the first body octet was flushed since the last {@link #reset()}
     * @throws InterruptedException if the wait is interrupted
     */
    boolean awaitStalledBody(Duration timeout) throws InterruptedException {
        return stalledBody.get().await(timeout.toMillis(), TimeUnit.MILLISECONDS);
    }

    /**
     * Forgets the recorded requests, the raw reply and the signal of a stalled body, and sets the answer back to
     * {@link Answer#GRANT}.
     */
    void reset() {
        received.clear();
        answer.set(Answer.GRANT);
        raw.set(null);
        stall.set(false);
        stalledBody.set(new CountDownLatch(1));
    }

    @Override
    public void close() {
        closing.countDown();
        server.stop(0);
        executor.shutdownNow();
    }

    private void handle(HttpExchange exchange) throws IOException {
        calls.incrementAndGet();
        try (exchange; InputStream in = exchange.getRequestBody()) {
            byte[] body = in.readAllBytes();
            Optional<String> authorization = Optional.ofNullable(
                    exchange.getRequestHeaders().getFirst("Authorization"));
            Received request;
            try {
                request = parse(authorization, body);
            } catch (Der.DerException e) {
                send(exchange, 400, "text/plain", new byte[]{'?'});
                return;
            }
            received.add(request);
            byte[] rawBody = raw.get();
            if (rawBody != null) {
                sendRaw(exchange, rawBody, stall.get());
                return;
            }
            Answer current = answer.get();
            switch (current) {
                case REDIRECT -> {
                    exchange.getResponseHeaders().set("Location", url().toString());
                    send(exchange, 302, TimestampTransport.REPLY, new byte[]{0});
                }
                case HTTP_ERROR -> send(exchange, 500, TimestampTransport.REPLY, new byte[]{0});
                case UNREADABLE -> send(exchange, 200, TimestampTransport.REPLY, new byte[]{0x30, 0x05, 0x01});
                case REJECTION -> send(exchange, 200, TimestampTransport.REPLY,
                        Der.sequence(Der.sequence(Der.integer(2))));
                case GRANT_WITHOUT_TOKEN -> send(exchange, 200, TimestampTransport.REPLY,
                        Der.sequence(Der.sequence(Der.integer(TimeStampRequests.GRANTED))));
                case WRONG_CONTENT_TYPE -> send(exchange, 200, "application/octet-stream", granted(request, current));
                default -> send(exchange, 200, TimestampTransport.REPLY, granted(request, current));
            }
        }
    }

    private void sendRaw(HttpExchange exchange, byte[] body, boolean stalled) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", TimestampTransport.REPLY);
        exchange.sendResponseHeaders(200, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            if (!stalled) {
                out.write(body);
                return;
            }
            out.write(body, 0, 1);
            out.flush();
            stalledBody.get().countDown();
            try {
                if (closing.await(10, TimeUnit.SECONDS)) {
                    return;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            out.write(body, 1, body.length - 1);
        }
    }

    private static void send(HttpExchange exchange, int status, String contentType, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private static Received parse(Optional<String> authorization, byte[] body) throws Der.DerException {
        List<Der.Element> fields = Der.parse(body).children(Der.TAG_SEQUENCE);
        // a TimeStampReq holds at least its version and its messageImprint (RFC 3161, 2.4.1); a shorter shape is
        // malformed and answered with HTTP 400
        if (fields.size() < 2) {
            throw new Der.DerException("request too short");
        }
        // RFC 3161, 2.4.1: version INTEGER { v1(1) }; integer() refuses a first field that is no INTEGER
        if (!BigInteger.ONE.equals(fields.getFirst().integer())) {
            throw new Der.DerException("request of another version than 1");
        }
        List<Der.Element> imprint = fields.get(1).children(Der.TAG_SEQUENCE);
        if (imprint.size() != 2) {
            throw new Der.DerException("message imprint malformed");
        }
        String algorithm = TimeStampRequests.TstInfo.algorithm(imprint.getFirst());
        BigInteger nonce = null;
        boolean certReq = false;
        for (Der.Element field : fields.subList(2, fields.size())) {
            if (field.tag() == Der.TAG_INTEGER) {
                nonce = field.integer();
            } else if (field.tag() == Der.BOOLEAN) {
                certReq = field.bool();
            }
        }
        return new Received(authorization, algorithm, imprint.get(1).octets(), nonce, certReq);
    }

    private byte[] granted(Received request, Answer current) {
        byte[] imprint = current == Answer.WRONG_IMPRINT
                ? TimeStampRequests.sha256(new byte[]{1, 2, 3})
                : request.imprint();
        BigInteger nonce = current == Answer.WRONG_NONCE || request.nonce() == null
                ? new BigInteger(64, random)
                : request.nonce();
        List<byte[]> fields = new ArrayList<>(List.of(
                Der.integer(1),
                Der.oid(POLICY),
                current == Answer.OTHER_HASH_ALGORITHM ? imprintOfSha512(imprint)
                        : TimeStampRequests.messageImprint(imprint),
                Der.integer(serials.getAndIncrement()),
                Der.generalizedTime(Instant.now())));
        if (current != Answer.WITHOUT_NONCE) {
            fields.add(Der.integer(nonce));
        }
        if (current == Answer.WRONG_TSA) {
            // the subject of the untrusted signer is no name of the signer of this authority
            fields.add(tsa(directoryName(TestCertificates.name(untrustedSigner))));
        }
        byte[] tstInfo = Der.sequence(fields.toArray(byte[][]::new));
        TestCertificates.Issued by = switch (current) {
            case UNTRUSTED_SIGNER -> untrustedSigner;
            case SIGNER_WITHOUT_TIME_STAMPING -> signerWithoutTimeStamping;
            default -> signer;
        };
        byte[] token = token(by, tstInfo, request.certReq());
        int status = current == Answer.GRANT_WITH_MODS ? TimeStampRequests.GRANTED_WITH_MODS
                : TimeStampRequests.GRANTED;
        return Der.sequence(Der.sequence(Der.integer(status)), token);
    }

    /**
     * Encodes a {@code MessageImprint} (RFC 3161, 2.4.1) that names the hash algorithm SHA-512.
     *
     * @param digest the octets of the hashed message, written as given
     * @return the DER of the {@code MessageImprint}
     */
    static byte[] imprintOfSha512(byte[] digest) {
        return Der.sequence(Der.sequence(Der.oid(TokenBuilder.DIGEST_OIDS.get("SHA-512"))), Der.octetString(digest));
    }

    /**
     * Builds a token over a {@code TSTInfo}, signed by the signer of this authority.
     *
     * @param tstInfo             the DER of the {@code TSTInfo}
     * @param includeCertificate whether the signer certificate is included
     * @return the DER of the {@code TimeStampToken}
     */
    byte[] token(byte[] tstInfo, boolean includeCertificate) {
        return token(signer, tstInfo, includeCertificate);
    }

    /**
     * Builds a token over a {@code TSTInfo}, signed by a given signer.
     *
     * @param by                 the signer
     * @param tstInfo            the DER of the {@code TSTInfo}
     * @param includeCertificate whether the signer certificate is included
     * @return the DER of the {@code TimeStampToken}
     */
    static byte[] token(TestCertificates.Issued by, byte[] tstInfo, boolean includeCertificate) {
        List<byte[]> middle = includeCertificate
                ? List.of(Der.tlv(Der.contextConstructed(0), encoded(by)))
                : List.of();
        return token(by, tstInfo, List.of(signingCertificateV2(by)), middle);
    }

    /**
     * Encodes the signed attribute {@code signingCertificateV2} (RFC 5035, 3) naming a certificate by its SHA-256.
     *
     * @param named the certificate
     * @return the DER of the attribute
     */
    static byte[] signingCertificateV2(TestCertificates.Issued named) {
        return Der.sequence(Der.oid(SIGNING_CERTIFICATE_V2), Der.setOf(Der.sequence(Der.sequence(Der.sequence(
                Der.octetString(TimeStampRequests.sha256(encoded(named))))))));
    }

    /**
     * Encodes the signed attribute {@code signingCertificate} (RFC 2634, 5.4) naming a certificate by its SHA-1.
     *
     * @param named the certificate
     * @return the DER of the attribute
     */
    static byte[] signingCertificate(TestCertificates.Issued named) {
        byte[] sha1 = digest("SHA-1", encoded(named));
        return Der.sequence(Der.oid(SIGNING_CERTIFICATE), Der.setOf(Der.sequence(Der.sequence(Der.sequence(
                Der.octetString(sha1))))));
    }

    /**
     * Builds a token over a {@code TSTInfo} with given signing certificate attributes and given fields between the
     * encapsulated content and the signer infos, such as {@code certificates [0]} and {@code crls [1]}.
     *
     * @param by          the signer
     * @param tstInfo     the DER of the {@code TSTInfo}
     * @param essAttributes the signing certificate attributes, each a complete attribute
     * @param middle      the encoded fields between the encapsulated content and the signer infos, in order
     * @return the DER of the {@code TimeStampToken}
     */
    static byte[] token(TestCertificates.Issued by, byte[] tstInfo, List<byte[]> essAttributes, List<byte[]> middle) {
        return builder(by, tstInfo).essAttributes(essAttributes).middle(middle).build();
    }

    /**
     * Builds a token whose {@code sid} names the issuer of the signer with given octets, the serial number being the
     * signer's; the signer certificate is carried in {@code certificates [0]}.
     *
     * @param by        the signer
     * @param tstInfo   the DER of the {@code TSTInfo}
     * @param sidIssuer the octets written as the issuer of the {@code IssuerAndSerialNumber}, which need not be a
     *                  valid name
     * @return the DER of the {@code TimeStampToken}
     */
    static byte[] tokenWithSidIssuer(TestCertificates.Issued by, byte[] tstInfo, byte[] sidIssuer) {
        return builder(by, tstInfo).middle(List.of(certificatesField(by))).sidIssuer(sidIssuer).build();
    }

    /**
     * Starts a token over a {@code TSTInfo} signed by a given signer. Without an override the builder makes the token
     * every {@code token(...)} method of this class makes: one {@code SignerInfo} whose {@code sid} is the
     * {@code IssuerAndSerialNumber} of the signer, the digest algorithm SHA-256 without parameters, the signed
     * attributes {@code contentType}, {@code messageDigest} and the {@code signingCertificateV2} of the signer, and the
     * signature function of the signer's key with SHA-256 ({@code ecdsa-with-SHA256} without parameters, or
     * {@code sha256WithRSAEncryption} with NULL parameters); no field between the encapsulated content and the signer
     * infos.
     *
     * @param by      the signer
     * @param tstInfo the DER of the {@code TSTInfo}
     * @return the builder
     */
    static TokenBuilder builder(TestCertificates.Issued by, byte[] tstInfo) {
        return new TokenBuilder(by, tstInfo);
    }

    /**
     * Encodes the signed attribute {@code contentType} (RFC 5652, 11.1) of the value {@code id-ct-TSTInfo}.
     *
     * @return the DER of the attribute
     */
    static byte[] contentTypeAttribute() {
        return attribute(CONTENT_TYPE, Der.oid(TimeStampRequests.ID_CT_TST_INFO));
    }

    /**
     * Encodes the signed attribute {@code messageDigest} (RFC 5652, 11.2) of a given digest.
     *
     * @param digest the octets of the digest
     * @return the DER of the attribute
     */
    static byte[] messageDigestAttribute(byte[] digest) {
        return attribute(MESSAGE_DIGEST, Der.octetString(digest));
    }

    /**
     * Encodes an attribute (RFC 5652, 5.3): its type and the set of its values. The values are written as given, so a
     * value may repeat.
     *
     * @param oid    the dotted object identifier of the attribute type
     * @param values the encoded values
     * @return the DER of the attribute
     */
    static byte[] attribute(String oid, byte[]... values) {
        return Der.sequence(Der.oid(oid), Der.setOf(values));
    }

    /**
     * Encodes the optional field {@code tsa [0] GeneralName} of a {@code TSTInfo} (RFC 3161, 2.4.2), which follows the
     * nonce. The tag is explicit, because {@code GeneralName} is a CHOICE (X.680, 31.2.7).
     *
     * @param generalName the DER of the {@code GeneralName}
     * @return the DER of the field
     */
    static byte[] tsa(byte[] generalName) {
        return Der.explicit(0, generalName);
    }

    /**
     * Encodes the {@code GeneralName} form {@code directoryName [4] Name} (RFC 5280, 4.2.1.6), explicitly tagged
     * because {@code Name} is a CHOICE.
     *
     * @param name the DER of the distinguished name
     * @return the DER of the {@code GeneralName}
     */
    static byte[] directoryName(byte[] name) {
        return Der.explicit(4, name);
    }

    /**
     * Encodes the {@code GeneralName} form {@code dNSName [2] IA5String} (RFC 5280, 4.2.1.6).
     *
     * @param host the DNS name, ASCII
     * @return the DER of the {@code GeneralName}
     */
    static byte[] dnsName(String host) {
        return primitiveName(2, host.getBytes(StandardCharsets.US_ASCII));
    }

    /**
     * Encodes the {@code GeneralName} form {@code rfc822Name [1] IA5String} (RFC 5280, 4.2.1.6).
     *
     * @param mailbox the mailbox, ASCII
     * @return the DER of the {@code GeneralName}
     */
    static byte[] rfc822Name(String mailbox) {
        return primitiveName(1, mailbox.getBytes(StandardCharsets.US_ASCII));
    }

    /**
     * Encodes the {@code GeneralName} form {@code uniformResourceIdentifier [6] IA5String} (RFC 5280, 4.2.1.6).
     *
     * @param uri the URI, ASCII
     * @return the DER of the {@code GeneralName}
     */
    static byte[] uniformResourceIdentifier(String uri) {
        return primitiveName(6, uri.getBytes(StandardCharsets.US_ASCII));
    }

    /**
     * Encodes the {@code GeneralName} form {@code iPAddress [7] OCTET STRING} (RFC 5280, 4.2.1.6).
     *
     * @param octets the octets of the address, four or sixteen for an address; any other number is written as given
     * @return the DER of the {@code GeneralName}
     */
    static byte[] ipAddress(byte[] octets) {
        return primitiveName(7, octets.clone());
    }

    /**
     * Encodes the {@code GeneralName} form {@code registeredID [8] OBJECT IDENTIFIER} (RFC 5280, 4.2.1.6).
     *
     * @param oid the dotted object identifier
     * @return the DER of the {@code GeneralName}
     */
    static byte[] registeredId(String oid) {
        byte[] encoded = Der.oid(oid);
        encoded[0] = (byte) Der.contextPrimitive(8);
        return encoded;
    }

    /**
     * Encodes the {@code GeneralName} form {@code otherName [0] OtherName} (RFC 5280, 4.2.1.6): the type id and the
     * value {@code [0] EXPLICIT}, here a UTF8String.
     *
     * @param typeId the dotted object identifier of the type
     * @param value  the value
     * @return the DER of the {@code GeneralName}
     */
    static byte[] otherName(String typeId, String value) {
        return implicit(0, Der.sequence(Der.oid(typeId), Der.explicit(0, Der.utf8String(value))));
    }

    /**
     * Encodes the {@code GeneralName} form {@code x400Address [3] ORAddress} (RFC 5280, 4.2.1.6) with a content of
     * one UTF8String; the content is no valid {@code ORAddress}, which neither the JDK nor the verification reads.
     *
     * @param value the value
     * @return the DER of the {@code GeneralName}
     */
    static byte[] x400Address(String value) {
        return implicit(3, Der.sequence(Der.utf8String(value)));
    }

    /**
     * Encodes a primitive {@code GeneralName} of a given tag number and content, valid or not.
     *
     * @param number  the tag number
     * @param content the content octets
     * @return the DER of the {@code GeneralName}
     */
    static byte[] primitiveName(int number, byte[] content) {
        return Der.tlv(Der.contextPrimitive(number), content);
    }

    /**
     * Encodes a constructed {@code GeneralName} of a given tag number and content, valid or not.
     *
     * @param number  the tag number
     * @param content the content octets
     * @return the DER of the {@code GeneralName}
     */
    static byte[] constructedName(int number, byte[] content) {
        return Der.tlv(Der.contextConstructed(number), content);
    }

    /** Replaces the tag of a constructed element by the implicit context-specific tag of a number. */
    private static byte[] implicit(int number, byte[] constructed) {
        byte[] tagged = constructed.clone();
        tagged[0] = (byte) Der.contextConstructed(number);
        return tagged;
    }

    /**
     * Encodes an {@code AlgorithmIdentifier} (RFC 5280, 4.1.1.2).
     *
     * @param oid        the dotted object identifier of the algorithm
     * @param parameters the encoded parameters, none for absent parameters
     * @return the DER of the identifier
     */
    static byte[] algorithmIdentifier(String oid, byte[]... parameters) {
        List<byte[]> parts = new ArrayList<>();
        parts.add(Der.oid(oid));
        parts.addAll(List.of(parameters));
        return Der.sequence(parts.toArray(byte[][]::new));
    }

    /**
     * Computes a digest.
     *
     * @param algorithm the JCA name of the digest, such as {@code SHA-384}
     * @param data      the data
     * @return the digest
     */
    static byte[] digest(String algorithm, byte[] data) {
        try {
            return MessageDigest.getInstance(algorithm).digest(data);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("digest not available: " + algorithm, e);
        }
    }

    /**
     * A builder of a {@code TimeStampToken} (RFC 3161, 2.4.2) whose every part a test may override, so a test can break
     * exactly one rule of the verification.
     */
    static final class TokenBuilder {

        /** The digest algorithms of RFC 5754, 2 by JCA name. */
        private static final Map<String, String> DIGEST_OIDS = Map.of(
                "SHA-256", TimeStampRequests.SHA_256,
                "SHA-384", "2.16.840.1.101.3.4.2.2",
                "SHA-512", "2.16.840.1.101.3.4.2.3");

        private final TestCertificates.Issued by;
        private final byte[] tstInfo;
        private final List<TestCertificates.Issued> otherSigners = new ArrayList<>();
        private String hash = "SHA-256";
        private byte @Nullable [] digestAlgorithm;
        private byte @Nullable [] signatureAlgorithm;
        private @Nullable String signatureName;
        private @Nullable List<byte[]> signedAttributes;
        private boolean withSignedAttributes = true;
        private @Nullable List<byte[]> essAttributes;
        private List<byte[]> middle = List.of();
        private byte @Nullable [] sidIssuer;
        private byte @Nullable [] sidKeyIdentifier;
        private String contentType = TimeStampRequests.ID_CT_TST_INFO;

        private TokenBuilder(TestCertificates.Issued by, byte[] tstInfo) {
            this.by = Objects.requireNonNull(by, "by");
            this.tstInfo = tstInfo.clone();
        }

        /**
         * Sets the hash of the token: the digest of the {@code messageDigest} attribute, the default digest algorithm
         * and the hash of the default signature function.
         *
         * @param jcaName {@code SHA-256}, {@code SHA-384} or {@code SHA-512}
         * @return this builder
         */
        TokenBuilder hash(String jcaName) {
            if (!DIGEST_OIDS.containsKey(jcaName)) {
                throw new IllegalArgumentException("no digest of RFC 5754: " + jcaName);
            }
            this.hash = jcaName;
            return this;
        }

        /**
         * Overrides the type of the encapsulated content (RFC 5652, 5.2); the signed attribute {@code contentType}
         * stays {@code id-ct-TSTInfo}.
         *
         * @param oid the dotted object identifier of the type
         * @return this builder
         */
        TokenBuilder encapsulatedType(String oid) {
            this.contentType = oid;
            return this;
        }

        /**
         * Overrides the {@code digestAlgorithm} of the {@code SignerInfo} and of the {@code SignedData}.
         *
         * @param identifier the DER of the {@code AlgorithmIdentifier}, with any parameters
         * @return this builder
         */
        TokenBuilder digestAlgorithm(byte[] identifier) {
            this.digestAlgorithm = identifier.clone();
            return this;
        }

        /**
         * Overrides the {@code signatureAlgorithm} of the {@code SignerInfo} and the function that signs.
         *
         * @param identifier the DER of the {@code AlgorithmIdentifier}, with any parameters
         * @param jcaName    the JCA name of the signature function that produces the signature value
         * @return this builder
         */
        TokenBuilder signatureAlgorithm(byte[] identifier, String jcaName) {
            this.signatureAlgorithm = identifier.clone();
            this.signatureName = jcaName;
            return this;
        }

        /**
         * Overrides the whole list of signed attributes, so an attribute may be dropped, repeated, given two values
         * or falsified; the {@linkplain #essAttributes(List) signing certificate attributes} are then not added.
         *
         * @param attributes the encoded attributes, each complete
         * @return this builder
         */
        TokenBuilder signedAttributes(List<byte[]> attributes) {
            this.signedAttributes = List.copyOf(attributes);
            return this;
        }

        /**
         * Leaves out the signed attributes: the {@code SignerInfo} carries none, and its signature covers the
         * {@code TSTInfo} itself.
         *
         * @return this builder
         */
        TokenBuilder withoutSignedAttributes() {
            this.withSignedAttributes = false;
            return this;
        }

        /**
         * Sets the signing certificate attributes that follow {@code contentType} and {@code messageDigest}.
         *
         * @param attributes the encoded attributes, each complete
         * @return this builder
         */
        TokenBuilder essAttributes(List<byte[]> attributes) {
            this.essAttributes = List.copyOf(attributes);
            return this;
        }

        /**
         * Sets the fields between the encapsulated content and the signer infos, such as {@code certificates [0]}
         * and {@code crls [1]}.
         *
         * @param fields the encoded fields, in order
         * @return this builder
         */
        TokenBuilder middle(List<byte[]> fields) {
            this.middle = List.copyOf(fields);
            return this;
        }

        /**
         * Writes the {@code sid} as {@code IssuerAndSerialNumber} with given octets as the issuer.
         *
         * @param issuer the octets of the issuer, which need not be a valid name
         * @return this builder
         */
        TokenBuilder sidIssuer(byte[] issuer) {
            this.sidIssuer = issuer.clone();
            this.sidKeyIdentifier = null;
            return this;
        }

        /**
         * Writes the {@code sid} as {@code [0] SubjectKeyIdentifier} (RFC 5652, 5.3) and the version of the
         * {@code SignerInfo} as 3.
         *
         * @param keyIdentifier the octets of the key identifier
         * @return this builder
         */
        TokenBuilder sidKeyIdentifier(byte[] keyIdentifier) {
            this.sidKeyIdentifier = keyIdentifier.clone();
            this.sidIssuer = null;
            return this;
        }

        /**
         * Adds a further {@code SignerInfo} of another signer, made with the same options and the
         * {@code signingCertificateV2} of that signer.
         *
         * @param other the further signer
         * @return this builder
         */
        TokenBuilder alsoSignedBy(TestCertificates.Issued other) {
            otherSigners.add(other);
            return this;
        }

        /**
         * Builds the token.
         *
         * @return the DER of the {@code TimeStampToken}
         */
        byte[] build() {
            byte[] digestIdentifier = digestAlgorithm != null
                    ? digestAlgorithm
                    : algorithmIdentifier(DIGEST_OIDS.get(hash));
            List<byte[]> signerInfos = new ArrayList<>();
            signerInfos.add(signerInfo(by, digestIdentifier));
            for (TestCertificates.Issued other : otherSigners) {
                signerInfos.add(signerInfo(other, digestIdentifier));
            }
            byte[] encapsulated = Der.sequence(Der.oid(contentType),
                    Der.explicit(0, Der.octetString(tstInfo)));
            List<byte[]> fields = new ArrayList<>(List.of(Der.integer(3), Der.setOf(digestIdentifier), encapsulated));
            fields.addAll(middle);
            fields.add(Der.setOf(signerInfos.toArray(byte[][]::new)));
            byte[] signedData = Der.sequence(fields.toArray(byte[][]::new));
            return Der.sequence(Der.oid(TimeStampRequests.ID_SIGNED_DATA), Der.explicit(0, signedData));
        }

        private byte[] signerInfo(TestCertificates.Issued signer, byte[] digestIdentifier) {
            boolean rsa = TestCertificates.isRsa(signer.keys());
            String function = signatureName != null ? signatureName
                    : hash.replace("-", "") + (rsa ? "withRSA" : "withECDSA");
            byte[] signatureIdentifier = signatureAlgorithm != null ? signatureAlgorithm : defaultSignature(rsa);
            List<byte[]> fields = new ArrayList<>();
            fields.add(Der.integer(sidKeyIdentifier != null ? 3 : 1));
            fields.add(sid(signer));
            fields.add(digestIdentifier);
            if (withSignedAttributes) {
                byte[][] attributes = attributes(signer).toArray(byte[][]::new);
                fields.add(Der.taggedSetOf(Der.contextConstructed(0), attributes));
                fields.add(signatureIdentifier);
                // the signature covers the DER of the signed attributes as a SET OF, the explicit SET tag in place of
                // the implicit [0] of the SignerInfo (RFC 5652, 5.4)
                fields.add(Der.octetString(TestCertificates.signature(signer.keys(), function, Der.setOf(attributes))));
            } else {
                // RFC 5652, 5.4: without signed attributes the signature covers the content octets of eContent
                fields.add(signatureIdentifier);
                fields.add(Der.octetString(TestCertificates.signature(signer.keys(), function, tstInfo)));
            }
            return Der.sequence(fields.toArray(byte[][]::new));
        }

        private List<byte[]> attributes(TestCertificates.Issued signer) {
            if (signedAttributes != null) {
                return signedAttributes;
            }
            List<byte[]> attributes = new ArrayList<>();
            attributes.add(contentTypeAttribute());
            attributes.add(messageDigestAttribute(digest(hash, tstInfo)));
            attributes.addAll(essAttributes != null && signer == by
                    ? essAttributes
                    : List.of(signingCertificateV2(signer)));
            return attributes;
        }

        private byte[] sid(TestCertificates.Issued signer) {
            if (sidKeyIdentifier != null) {
                return Der.tlv(Der.contextPrimitive(0), sidKeyIdentifier);
            }
            byte[] issuer = sidIssuer != null && signer == by
                    ? sidIssuer
                    : signer.certificate().getIssuerX500Principal().getEncoded();
            return Der.sequence(issuer, Der.integer(signer.certificate().getSerialNumber()));
        }

        private byte[] defaultSignature(boolean rsa) {
            String suffix = hash.substring(hash.indexOf('-') + 1);
            if (rsa) {
                String oid = switch (suffix) {
                    case "384" -> TestCertificates.SHA384_WITH_RSA;
                    case "512" -> TestCertificates.SHA512_WITH_RSA;
                    default -> TestCertificates.SHA256_WITH_RSA;
                };
                return algorithmIdentifier(oid, Der.nullValue());
            }
            String oid = switch (suffix) {
                case "384" -> TestCertificates.ECDSA_WITH_SHA384;
                case "512" -> TestCertificates.ECDSA_WITH_SHA512;
                default -> TestCertificates.ECDSA_WITH_SHA256;
            };
            return algorithmIdentifier(oid);
        }
    }

    /**
     * Encodes the field {@code certificates [0] IMPLICIT CertificateSet} of a {@code SignedData} (RFC 5652, 5.1).
     *
     * @param certificates the certificates in order
     * @return the DER of the field
     */
    static byte[] certificatesField(TestCertificates.Issued... certificates) {
        List<byte[]> encodings = new ArrayList<>();
        for (TestCertificates.Issued certificate : certificates) {
            encodings.add(encoded(certificate));
        }
        return Der.tlv(Der.contextConstructed(0), Der.concat(encodings.toArray(byte[][]::new)));
    }

    private static byte[] encoded(TestCertificates.Issued issued) {
        try {
            return issued.certificate().getEncoded();
        } catch (CertificateEncodingException e) {
            throw new IllegalStateException("the certificate cannot be encoded", e);
        }
    }
}
