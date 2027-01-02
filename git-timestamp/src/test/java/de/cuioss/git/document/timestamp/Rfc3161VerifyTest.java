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

import static java.nio.charset.StandardCharsets.US_ASCII;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.security.Security;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.logging.LogRecord;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.http.client.handler.HttpHandler;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * GDR-TSA-2: the provider {@code rfc3161} verifies a stored token against the object id and {@code timestamp.trust},
 * reporting the time the token proves, an imprint mismatch, or an invalid signature, also for a token that cannot be
 * read. The tokens come from the in-process test authority, over TLS on the loopback address, without network access.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("GDR-TSA-2: verifying a timestamp token")
class Rfc3161VerifyTest {

    private static final String REPOSITORY = "documents";
    private static final ClosingFixtures FIXTURES = new ClosingFixtures();
    private static final String COMMON_NAME = "2.5.4.3";
    private static final int PRINTABLE_STRING = 0x13;
    private static final long CHILD_TIMEOUT_SECONDS = 120;
    /** The object identifier of SHA-1 (RFC 3279, 2.2.1). */
    private static final String SHA_1 = "1.3.14.3.2.26";
    /** The object identifier of MD5 (RFC 3279, 2.2.1). */
    private static final String MD5 = "1.2.840.113549.2.5";
    /** The object identifier of the content type {@code id-data} (RFC 5652, 4). */
    private static final String ID_DATA = "1.2.840.113549.1.7.1";
    /** The digests of RFC 5754, 2 by JCA name. */
    private static final List<String> HASHES = List.of("SHA-256", "SHA-384", "SHA-512");
    /** An RSA key size the default {@code jdk.certpath.disabledAlgorithms} of OpenJDK disables. */
    private static final int WEAK_RSA_KEY_SIZE = 512;
    /** An entry of {@code jdk.certpath.disabledAlgorithms} that limits the RSA key size without a further constraint. */
    private static final Pattern RSA_KEY_SIZE_CONSTRAINT = Pattern.compile("RSA\\s+keySize\\s*(<=?)\\s*(\\d+)");
    /** The common name of the signer that carries a {@code dNSName}. */
    private static final String TSA_COMMON_NAME = "tsa with dns name";
    /** The {@code dNSName} of that signer, in the domain reserved for examples (RFC 2606, 3). */
    private static final String TSA_DNS_NAME = "tsa.example.org";
    /** A DNS name that signer does not carry. */
    private static final String OTHER_DNS_NAME = "other.example.org";
    /** The {@code rfc822Name} of the signer with alternative names. */
    private static final String TSA_MAILBOX = "tsa@example.org";
    /** A mailbox that signer does not carry. */
    private static final String OTHER_MAILBOX = "other@example.org";
    /** An {@code rfc822Name} that is a domain alone, compared exactly as it has no {@code @}. */
    private static final String TSA_MAIL_DOMAIN = "example.net";
    /** A {@code uniformResourceIdentifier} without a host, compared exactly. */
    private static final String TSA_URN = "urn:example:tsa";
    /** The {@code uniformResourceIdentifier} of the signer with alternative names. */
    private static final String TSA_URI = "https://tsa.example.org/rfc3161";
    /** A URI that signer does not carry. */
    private static final String OTHER_URI = "https://other.example.org/rfc3161";
    /** The {@code registeredID} of the signer with alternative names, an arc of the example OID tree. */
    private static final String TSA_REGISTERED_ID = "1.2.3.4.2";
    /** A registered id that signer does not carry. */
    private static final String OTHER_REGISTERED_ID = "1.2.3.4.3";
    /** The type id of the {@code otherName} of the signer with constructed names. */
    private static final String OTHER_NAME_TYPE = "1.2.3.4.4";
    /** Another type id of an {@code otherName}. */
    private static final String OTHER_OTHER_NAME_TYPE = "1.2.3.4.5";
    /** The value of the {@code otherName} of the signer with constructed names. */
    private static final String TSA_OTHER_NAME = "tsa other name";
    /** The value of the {@code x400Address} of the signer with constructed names. */
    private static final String TSA_X400_ADDRESS = "tsa x400 address";
    /** A value of an {@code otherName} or {@code x400Address} that signer does not carry. */
    private static final String OTHER_CONSTRUCTED_VALUE = "another constructed name";
    /** An octet outside ASCII, so outside an IA5String (X.680, 41). */
    private static final byte NON_ASCII = (byte) 0xE9;
    /** The object identifier of {@code id-RSASSA-PSS} (RFC 4055, 3.1). */
    private static final String ID_RSASSA_PSS = "1.2.840.113549.1.1.10";
    /** The object identifier of {@code id-mgf1} (RFC 4055, 2.2). */
    private static final String ID_MGF1 = "1.2.840.113549.1.1.8";
    /** The form of algorithm parameters that is a NULL with content octets, malformed (X.690, 8.8.2). */
    private static final String NULL_WITH_CONTENT = "a NULL with content";
    /** The form of algorithm parameters that is a constructed NULL, malformed (X.690, 8.8.1). */
    private static final String CONSTRUCTED_NULL = "a constructed NULL";
    /** The {@code uniformResourceIdentifier} of a signer that names the default port of HTTPS. */
    private static final String TSA_URI_WITH_PORT = "https://tsa.example.org:443/rfc3161";

    private static TestCertificates.Issued ca;
    private static TestCertificates.Issued signer;
    private static TestCertificates.Issued rsaCa;
    private static TestCertificates.Issued rsaSigner;
    private static TestTimestampAuthority authority;
    private static HttpClient client;

    @TempDir
    static Path directory;

    @BeforeAll
    static void startAuthority() throws IOException {
        ca = TestCertificates.ca("test ca");
        var tls = TestCertificates.tls(ca);
        signer = TestCertificates.signer(ca, "test tsa", true);
        rsaCa = TestCertificates.rsaCa("test rsa ca");
        rsaSigner = TestCertificates.rsaSigner(rsaCa, "test rsa tsa");
        authority = FIXTURES.add(new TestTimestampAuthority(tls, ca, signer), TestTimestampAuthority::close);
        client = FIXTURES.add(authority.clientHandler(ca), HttpHandler::close).createHttpClient();
    }

    @AfterAll
    static void stopAuthority() {
        FIXTURES.closeAll();
    }

    @BeforeEach
    void resetAuthority() {
        authority.reset();
    }

    private static Rfc3161AnchorProvider provider(X509Certificate trusted) throws IOException {
        Path trust = Files.writeString(directory.resolve(Generators.letterStrings(12, 20).next() + ".pem"),
                TestCertificates.pem(trusted), US_ASCII);
        Map<String, Object> section = new HashMap<>();
        section.put("url", authority.url().toString());
        section.put("trust", List.of(trust.toString()));
        StoreResult<Rfc3161AnchorProvider> built = Rfc3161AnchorProvider.from(Map.of("timestamp", section), client);
        assertTrue(built.isOk(), () -> "the provider is built: " + built.detail());
        return built.value();
    }

    private static Rfc3161AnchorProvider provider() throws IOException {
        return provider(ca.certificate());
    }

    private static ObjectId subject() {
        return ObjectId.fromRaw(TimeStampRequests.sha256(Generators.letterStrings(8, 16).next().getBytes(US_ASCII)));
    }

    private static byte[] obtain(Rfc3161AnchorProvider provider, ObjectId subject) {
        var obtained = provider.obtain(REPOSITORY, subject, Instant.now(), new byte[0]);
        assertTrue(obtained.isOk(), () -> "obtained: " + obtained.detail());
        return obtained.value();
    }

    private static void assertRejected(StoreOutcome outcome, String detail, StoreResult<Instant> result) {
        assertAll(
                () -> assertEquals(outcome, result.outcome(), "outcome"),
                () -> assertEquals(detail, result.detail(), "detail"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        GitTimestampLogMessages.WARN.PROOF_REJECTED.resolveIdentifierString()));
    }

    @Test
    @DisplayName("GDR-TSA-2: a token of the authority verifies with the time it states")
    void shouldVerifyToken() throws Exception {
        var provider = provider();
        var subject = subject();
        byte[] token = obtain(provider, subject);

        var result = provider.verify(subject, token, new byte[0]);

        assertTrue(result.isOk(), () -> "verified: " + result.detail());
        assertEquals(TimeStampRequests.tstInfo(token).genTime(), result.value(), "the time the token states");
    }

    @Test
    @DisplayName("GDR-TSA-2: the previous proof is ignored, rfc3161 forms no chain")
    void shouldIgnorePreviousProof() throws Exception {
        var provider = provider();
        var subject = subject();
        byte[] token = obtain(provider, subject);
        byte[] unrelated = Generators.letterStrings(40, 80).next().getBytes(US_ASCII);

        var result = provider.verify(subject, token, unrelated);

        assertTrue(result.isOk(), () -> "verified with any previous proof: " + result.outcome());
    }

    @Test
    @DisplayName("GDR-TSA-2: a token for another object id is IMPRINT_MISMATCH")
    void shouldReportImprintMismatch() throws Exception {
        var provider = provider();
        byte[] token = obtain(provider, subject());

        var result = provider.verify(subject(), token, new byte[0]);

        assertRejected(StoreOutcome.IMPRINT_MISMATCH, Rfc3161AnchorProvider.IMPRINT_MISMATCH, result);
    }

    @Test
    @DisplayName("GDR-TSA-2: a token with a flipped signature byte is SIGNATURE_INVALID")
    void shouldRejectFlippedSignature() throws Exception {
        var provider = provider();
        var subject = subject();
        byte[] token = obtain(provider, subject);
        // the signature OCTET STRING closes the SignerInfo, the SignedData and the ContentInfo, so the last octet of
        // the token is the last octet of the signature value
        token[token.length - 1] ^= 0x01;

        var result = provider.verify(subject, token, new byte[0]);

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.SIGNATURE_MISMATCH, result);
    }

    private static byte[] tstInfo(ObjectId subject) {
        return Der.sequence(Der.integer(1), Der.oid(TestTimestampAuthority.POLICY),
                TimeStampRequests.messageImprint(TimeStampRequests.imprint(subject)), Der.integer(1),
                Der.generalizedTime(Instant.now()));
    }

    @Test
    @DisplayName("GDR-TSA-2: a token signed by a certificate outside timestamp.trust is SIGNATURE_INVALID")
    void shouldRejectUntrustedSigner() throws Exception {
        var subject = subject();
        var untrusted = TestCertificates.signer(TestCertificates.ca("untrusted ca"), "untrusted tsa", true);
        byte[] token = TestTimestampAuthority.token(untrusted, tstInfo(subject), true);

        var result = provider().verify(subject, token, new byte[0]);

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.UNTRUSTED, result);
    }

    @Test
    @DisplayName("GDR-TSA-2: a signer certificate without id-kp-timeStamping is SIGNATURE_INVALID (RFC 3161, 2.3)")
    void shouldRejectSignerWithoutTimeStamping() throws Exception {
        var subject = subject();
        var withoutPurpose = TestCertificates.signer(ca, "tsa without time stamping", false);
        byte[] token = TestTimestampAuthority.token(withoutPurpose, tstInfo(subject), true);

        var result = provider().verify(subject, token, new byte[0]);

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.NOT_TIMESTAMPING, result);
    }

    @Test
    @DisplayName("GDR-TSA-2: a signer whose key usage is keyEncipherment only is SIGNATURE_INVALID (RFC 5280, 4.2.1.12)")
    void shouldRejectInconsistentKeyUsage() throws Exception {
        var subject = subject();
        var encipherer = TestCertificates.signer(ca, "tsa enciphering", true, TestCertificates.KEY_ENCIPHERMENT_ONLY);
        byte[] token = TestTimestampAuthority.token(encipherer, tstInfo(subject), true);

        var throughPath = provider().verify(subject, token, new byte[0]);
        var trustedDirectly = provider(encipherer.certificate()).verify(subject, token, new byte[0]);

        assertAll(
                () -> assertEquals(StoreOutcome.SIGNATURE_INVALID, throughPath.outcome(), "path branch"),
                () -> assertEquals(TimeStampTokens.NOT_TIMESTAMPING, throughPath.detail(), "detail of the path branch"),
                () -> assertEquals(StoreOutcome.SIGNATURE_INVALID, trustedDirectly.outcome(), "direct trust"),
                () -> assertEquals(TimeStampTokens.NOT_TIMESTAMPING, trustedDirectly.detail(),
                        "detail of the direct trust"));
    }

    @Test
    @DisplayName("GDR-TSA-2: the path is built to the exact signer past an intermediate of the same subject name")
    void shouldBuildPathPastSameNameIntermediate() throws Exception {
        var subject = subject();
        var decoy = TestCertificates.intermediate(ca, "intermediate");
        var issuing = TestCertificates.intermediate(ca, "intermediate");
        var below = TestCertificates.signer(issuing, "tsa below intermediate", true);
        byte[] token = TestTimestampAuthority.token(below, tstInfo(subject),
                List.of(TestTimestampAuthority.signingCertificateV2(below)),
                List.of(TestTimestampAuthority.certificatesField(decoy, issuing, below)));

        var result = provider().verify(subject, token, new byte[0]);

        assertTrue(result.isOk(), () -> "verified: " + result.detail());
    }

    @Test
    @DisplayName("GDR-TSA-2: a signer certified through one carried intermediate verifies, without it it is untrusted")
    void shouldBuildPathThroughCarriedIntermediate() throws Exception {
        var subject = subject();
        var issuing = TestCertificates.intermediate(ca, "single intermediate");
        var below = TestCertificates.signer(issuing, "tsa below single intermediate", true);
        List<byte[]> ess = List.of(TestTimestampAuthority.signingCertificateV2(below));
        byte[] withIntermediate = TestTimestampAuthority.token(below, tstInfo(subject), ess,
                List.of(TestTimestampAuthority.certificatesField(issuing, below)));
        byte[] withoutIntermediate = TestTimestampAuthority.token(below, tstInfo(subject), ess,
                List.of(TestTimestampAuthority.certificatesField(below)));
        var provider = provider();

        var withResult = provider.verify(subject, withIntermediate, new byte[0]);
        var withoutResult = provider.verify(subject, withoutIntermediate, new byte[0]);

        assertAll(
                () -> assertTrue(withResult.isOk(), () -> "with the intermediate: " + withResult.detail()),
                () -> assertEquals(StoreOutcome.SIGNATURE_INVALID, withoutResult.outcome(), "without it"),
                () -> assertEquals(TimeStampTokens.UNTRUSTED, withoutResult.detail(), "detail without it"));
    }

    @Test
    @DisplayName("GDR-TSA-2: a certificate of timestamp.trust that is no CA anchors no path (RFC 5280, 4.2.1.9)")
    void shouldAnchorNoPathAtCertificateThatIsNoCa() throws Exception {
        var subject = subject();
        var pinned = TestCertificates.signer(ca, "pinned tsa", true);
        var below = TestCertificates.signer(pinned, "tsa below pinned tsa", true);
        byte[] ofPinned = TestTimestampAuthority.token(pinned, tstInfo(subject), true);
        byte[] ofBelow = TestTimestampAuthority.token(below, tstInfo(subject), true);
        var provider = provider(pinned.certificate());

        var pinnedResult = provider.verify(subject, ofPinned, new byte[0]);
        var belowResult = provider.verify(subject, ofBelow, new byte[0]);

        assertAll(
                () -> assertTrue(pinnedResult.isOk(), () -> "the pinned signer itself: " + pinnedResult.detail()),
                () -> assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.UNTRUSTED, belowResult));
    }

    @Test
    @DisplayName("GDR-TSA-2: a path through a carried certificate that is no CA is untrusted (RFC 5280, 4.2.1.9)")
    void shouldRejectPathThroughCertificateThatIsNoCa() throws Exception {
        var subject = subject();
        var noCa = TestCertificates.signer(ca, "issuer that is no ca", true);
        var below = TestCertificates.signer(noCa, "tsa below no ca", true);
        byte[] token = TestTimestampAuthority.token(below, tstInfo(subject),
                List.of(TestTimestampAuthority.signingCertificateV2(below)),
                List.of(TestTimestampAuthority.certificatesField(noCa, below)));

        var result = provider().verify(subject, token, new byte[0]);

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.UNTRUSTED, result);
    }

    @ParameterizedTest
    @CsvSource({"16, true", "17, false"})
    @DisplayName("GDR-TSA-2: a path holds at most 16 certificates, the signer counted and the trusted one not")
    void shouldAcceptPathOfAtMost16Certificates(int certificates, boolean verified) throws Exception {
        var subject = subject();
        var carried = new ArrayList<TestCertificates.Issued>();
        var issuing = ca;
        for (int count = 1; count < certificates; count++) {
            issuing = TestCertificates.intermediate(issuing, "long path " + count);
            carried.add(issuing);
        }
        var below = TestCertificates.signer(issuing, "tsa below a long path", true);
        carried.add(below);
        byte[] token = TestTimestampAuthority.token(below, tstInfo(subject),
                List.of(TestTimestampAuthority.signingCertificateV2(below)),
                List.of(TestTimestampAuthority.certificatesField(carried.toArray(TestCertificates.Issued[]::new))));

        var result = provider().verify(subject, token, new byte[0]);

        assertEquals(verified, result.isOk(), () -> "verified: " + result.detail());
        assertEquals(verified ? null : TimeStampTokens.UNTRUSTED, result.detail(), "detail");
    }

    @Test
    @DisplayName("GDR-TSA-2: an encapsulated content of another type than id-ct-TSTInfo is an unreadable token")
    void shouldRejectOtherEncapsulatedContentType() throws Exception {
        var subject = subject();
        byte[] token = TestTimestampAuthority.builder(signer, tstInfo(subject))
                .middle(List.of(TestTimestampAuthority.certificatesField(signer))).encapsulatedType(ID_DATA).build();

        var result = provider().verify(subject, token, new byte[0]);

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.UNREADABLE, result);
    }

    @Test
    @DisplayName("GDR-TSA-2: an imprint that names another hash algorithm than SHA-256 is IMPRINT_MISMATCH")
    void shouldReportImprintOfOtherHashAlgorithm() throws Exception {
        var subject = subject();
        byte[] info = Der.sequence(Der.integer(1), Der.oid(TestTimestampAuthority.POLICY),
                TestTimestampAuthority.imprintOfSha512(TimeStampRequests.imprint(subject)), Der.integer(1),
                Der.generalizedTime(Instant.now()));
        byte[] token = TestTimestampAuthority.token(signer, info, true);

        var result = provider().verify(subject, token, new byte[0]);

        assertRejected(StoreOutcome.IMPRINT_MISMATCH, Rfc3161AnchorProvider.IMPRINT_MISMATCH, result);
    }

    private static byte[] openssl(String name) throws IOException {
        try (InputStream in = Objects.requireNonNull(
                     Rfc3161VerifyTest.class.getResourceAsStream("/openssl/" + name), name)) {
            return in.readAllBytes();
        }
    }

    private static Rfc3161AnchorProvider providerTrustingOpenssl(String ca) throws IOException {
        Path trust = Files.write(directory.resolve(ca), openssl(ca));
        var built = Rfc3161AnchorProvider.from(Map.of("timestamp",
                Map.of("url", authority.url().toString(), "trust", List.of(trust.toString()))), client);
        assertTrue(built.isOk(), () -> "the provider is built: " + built.detail());
        return built.value();
    }

    /**
     * Two tokens {@code openssl ts -reply} 3.0.2 made about the subject: one signed with ECDSA on P-256 and named by
     * {@code signingCertificateV2}, one signed with RSA and SHA-512 and named by {@code signingCertificate}. They prove
     * the reader against a writer that shares no code with it.
     */
    @ParameterizedTest
    @CsvSource({"ec, 2027-01-02T10:28:05Z", "rsa, 2027-01-02T10:28:06Z"})
    @DisplayName("GDR-TSA-2: a token made by OpenSSL verifies, and with one changed octet it does not")
    void shouldVerifyTokenOfOpenssl(String key, Instant stated) throws Exception {
        var subject = ObjectId.fromString("dff528fa7f919a6b1b462b49287c88f8a5dac084");
        byte[] token = openssl(key + "-token.der");
        var provider = providerTrustingOpenssl(key + "-ca.pem");
        byte[] changedSignature = token.clone();
        changedSignature[token.length - 1] ^= 0x01;
        byte[] changedTime = token.clone();
        changedTime[indexOf(token, Der.generalizedTime(stated)) + 2] ^= 0x01;

        var verified = provider.verify(subject, token, new byte[0]);
        var ofChangedSignature = provider.verify(subject, changedSignature, new byte[0]);
        var ofChangedTime = provider.verify(subject, changedTime, new byte[0]);

        assertAll(
                () -> assertEquals(StoreResult.ok(stated), verified, "the token as OpenSSL wrote it"),
                () -> assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.SIGNATURE_MISMATCH,
                        ofChangedSignature),
                () -> assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.ATTRIBUTES_MISMATCH,
                        ofChangedTime));
    }

    private static int indexOf(byte[] octets, byte[] searched) {
        for (int index = 0; index <= octets.length - searched.length; index++) {
            if (Arrays.equals(octets, index, index + searched.length, searched, 0, searched.length)) {
                return index;
            }
        }
        throw new IllegalArgumentException("the octets are not contained");
    }

    @Test
    @DisplayName("GDR-TSA-2: a cyclic set of carried certificates ends the path search as untrusted")
    void shouldEndPathSearchOnCycle() throws Exception {
        var subject = subject();
        // x is issued under the name y, y under the name x: following issuers from the signer returns to x
        var outsideY = TestCertificates.intermediate(ca, "cycle y");
        var x = TestCertificates.intermediate(outsideY, "cycle x");
        var y = TestCertificates.intermediate(x, "cycle y");
        var below = TestCertificates.signer(x, "tsa below cycle", true);
        byte[] token = TestTimestampAuthority.token(below, tstInfo(subject),
                List.of(TestTimestampAuthority.signingCertificateV2(below)),
                List.of(TestTimestampAuthority.certificatesField(x, y, below)));

        var result = provider().verify(subject, token, new byte[0]);

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.UNTRUSTED, result);
    }

    /**
     * Every carried certificate that names itself its issuer multiplies the paths of the search, which tries them in
     * the order the token carries them: three leave the valid path within the 256 examined, seven put it beyond.
     */
    @ParameterizedTest
    @CsvSource({"3, true", "7, false"})
    @DisplayName("GDR-TSA-2: a token whose valid path comes after 256 others is untrusted")
    void shouldExamineAtMost256Paths(int decoys, boolean verified) throws Exception {
        var subject = subject();
        var name = "many paths";
        var issuing = TestCertificates.intermediate(ca, name);
        var below = TestCertificates.signer(issuing, "tsa below many paths", true);
        var carried = new ArrayList<TestCertificates.Issued>();
        for (int count = 0; count < decoys; count++) {
            carried.add(TestCertificates.ca(name));
        }
        carried.add(issuing);
        carried.add(below);
        byte[] token = TestTimestampAuthority.token(below, tstInfo(subject),
                List.of(TestTimestampAuthority.signingCertificateV2(below)),
                List.of(TestTimestampAuthority.certificatesField(carried.toArray(TestCertificates.Issued[]::new))));

        var result = provider().verify(subject, token, new byte[0]);

        if (verified) {
            assertTrue(result.isOk(), () -> "verified: " + result.detail());
        } else {
            assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.UNTRUSTED, result);
        }
    }

    @Test
    @DisplayName("GDR-TSA-2: a path through an intermediate expired at the token's time is untrusted")
    void shouldRejectPathThroughExpiredIntermediate() throws Exception {
        var subject = subject();
        Instant now = Instant.now();
        var expired = TestCertificates.intermediate(ca, "expired intermediate", now.minus(Duration.ofDays(10)),
                now.minus(Duration.ofDays(5)));
        var below = TestCertificates.signer(expired, "tsa below expired intermediate", true);
        byte[] token = TestTimestampAuthority.token(below, tstInfo(subject),
                List.of(TestTimestampAuthority.signingCertificateV2(below)),
                List.of(TestTimestampAuthority.certificatesField(expired, below)));

        var result = provider().verify(subject, token, new byte[0]);

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.UNTRUSTED, result);
    }

    @Test
    @DisplayName("GDR-TSA-2: a trusted CA certificate expired at the token's time still ends a path (RFC 5280, 6.1)")
    void shouldAcceptPathToExpiredTrustedCa() throws Exception {
        var subject = subject();
        Instant now = Instant.now();
        var expired = TestCertificates.intermediate(ca, "expired trusted ca", now.minus(Duration.ofDays(10)),
                now.minus(Duration.ofDays(5)));
        var below = TestCertificates.signer(expired, "tsa below expired trusted ca", true);

        var result = provider(expired.certificate()).verify(subject,
                TestTimestampAuthority.token(below, tstInfo(subject), true), new byte[0]);

        assertTrue(result.isOk(), () -> "verified: " + result.detail());
    }

    @Test
    @DisplayName("GDR-TSA-2: no issuer is retrieved over AIA even when the JVM enables it; CertPathBuilder would")
    void shouldRetrieveNoIssuerOverAia() throws Exception {
        // the PKIX builder of OpenJDK reads the property once per JVM, so the case runs in a JVM of its own
        Path report = directory.resolve(Generators.letterStrings(12, 20).next() + ".properties");
        Path output = directory.resolve(Generators.letterStrings(12, 20).next() + ".log");
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        Process child = new ProcessBuilder(java.toString(), "-D" + AiaRetrievalProbe.ENABLE_AIA + "=true",
                "-cp", System.getProperty("java.class.path"), AiaRetrievalProbe.class.getName(), report.toString())
                .redirectErrorStream(true)
                .redirectOutput(output.toFile())
                .start();
        boolean ended;
        try {
            ended = child.waitFor(Duration.ofSeconds(CHILD_TIMEOUT_SECONDS));
        } finally {
            child.destroyForcibly();
        }

        assertTrue(ended, "the child JVM ends in time");
        assertEquals(0, child.exitValue(), () -> "the child JVM succeeds: " + readQuietly(output));
        var properties = new Properties();
        try (var reader = Files.newBufferedReader(report)) {
            properties.load(reader);
        }
        assertAll(
                () -> assertEquals("true", properties.getProperty(AiaRetrievalProbe.CONTROL_BUILT),
                        "the control builds a path over AIA"),
                () -> assertTrue(Integer.parseInt(properties.getProperty(AiaRetrievalProbe.CONTROL_REQUESTS)) > 0,
                        "the control made the server see a request"),
                () -> assertEquals(TimeStampTokens.UNTRUSTED, properties.getProperty(AiaRetrievalProbe.VERIFY_DETAIL),
                        "the token whose intermediate is only reachable over AIA is untrusted"),
                () -> assertEquals("0", properties.getProperty(AiaRetrievalProbe.VERIFY_REQUESTS),
                        "the verification made no request"));
    }

    private static String readQuietly(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            return "(the output cannot be read: " + e.getMessage() + ")";
        }
    }

    private static byte[] name(int stringTag, String commonName) {
        byte[] value = Der.tlv(stringTag, commonName.getBytes(UTF_8));
        return Der.sequence(Der.setOf(Der.sequence(Der.oid(COMMON_NAME), value)));
    }

    @Test
    @DisplayName("GDR-TSA-2: the sid names the issuer by its name, whatever its string encoding (RFC 5652, 10.2.4)")
    void shouldIdentifySignerByIssuerName() throws Exception {
        var subject = subject();
        // the test certificates encode the common name as UTF8String; the sid repeats it as PrintableString
        byte[] printable = TestTimestampAuthority.tokenWithSidIssuer(signer, tstInfo(subject),
                name(PRINTABLE_STRING, "test ca"));
        byte[] other = TestTimestampAuthority.tokenWithSidIssuer(signer, tstInfo(subject),
                name(PRINTABLE_STRING, "other ca"));
        byte[] malformed = TestTimestampAuthority.tokenWithSidIssuer(signer, tstInfo(subject),
                Der.sequence(Der.integer(1)));
        var provider = provider();

        var printableResult = provider.verify(subject, printable, new byte[0]);
        var otherResult = provider.verify(subject, other, new byte[0]);
        var malformedResult = provider.verify(subject, malformed, new byte[0]);

        assertAll(
                () -> assertTrue(printableResult.isOk(), () -> "PrintableString issuer: " + printableResult.detail()),
                () -> assertEquals(TimeStampTokens.SIGNER_UNKNOWN, otherResult.detail(), "another issuer name"),
                () -> assertEquals(TimeStampTokens.SIGNER_UNKNOWN, malformedResult.detail(), "a malformed name"));
    }

    @Test
    @DisplayName("GDR-TSA-2: two certificates fields or crls before certificates are an unreadable token")
    void shouldRefuseMisplacedSignedDataFields() throws Exception {
        var subject = subject();
        byte[] certificates = TestTimestampAuthority.certificatesField(signer);
        byte[] crls = Der.tlv(Der.contextConstructed(1), new byte[0]);
        List<byte[]> ess = List.of(TestTimestampAuthority.signingCertificateV2(signer));
        byte[] twice = TestTimestampAuthority.token(signer, tstInfo(subject), ess, List.of(certificates, certificates));
        byte[] outOfOrder = TestTimestampAuthority.token(signer, tstInfo(subject), ess, List.of(crls, certificates));
        byte[] inOrder = TestTimestampAuthority.token(signer, tstInfo(subject), ess, List.of(certificates, crls));
        var provider = provider();

        var twiceResult = provider.verify(subject, twice, new byte[0]);
        var outOfOrderResult = provider.verify(subject, outOfOrder, new byte[0]);
        var inOrderResult = provider.verify(subject, inOrder, new byte[0]);

        assertAll(
                () -> assertEquals(TimeStampTokens.UNREADABLE, twiceResult.detail(), "two certificates fields"),
                () -> assertEquals(TimeStampTokens.UNREADABLE, outOfOrderResult.detail(), "crls before certificates"),
                () -> assertTrue(inOrderResult.isOk(), () -> "certificates then crls: " + inOrderResult.detail()));
    }

    @Test
    @DisplayName("GDR-TSA-2: signingCertificate and signingCertificateV2 together are evaluated independently")
    void shouldEvaluateBothSigningCertificateAttributes() throws Exception {
        var subject = subject();
        var other = TestCertificates.signer(ca, "another tsa", true);
        List<byte[]> middle = List.of(TestTimestampAuthority.certificatesField(signer));
        byte[] both = TestTimestampAuthority.token(signer, tstInfo(subject),
                List.of(TestTimestampAuthority.signingCertificate(signer),
                        TestTimestampAuthority.signingCertificateV2(signer)), middle);
        byte[] v1Only = TestTimestampAuthority.token(signer, tstInfo(subject),
                List.of(TestTimestampAuthority.signingCertificate(signer)), middle);
        byte[] disagreeing = TestTimestampAuthority.token(signer, tstInfo(subject),
                List.of(TestTimestampAuthority.signingCertificate(signer),
                        TestTimestampAuthority.signingCertificateV2(other)), middle);
        byte[] twoV2 = TestTimestampAuthority.token(signer, tstInfo(subject),
                List.of(TestTimestampAuthority.signingCertificateV2(signer),
                        TestTimestampAuthority.signingCertificateV2(signer)), middle);
        var provider = provider();

        var bothResult = provider.verify(subject, both, new byte[0]);
        var v1Result = provider.verify(subject, v1Only, new byte[0]);
        var disagreeingResult = provider.verify(subject, disagreeing, new byte[0]);
        var twoV2Result = provider.verify(subject, twoV2, new byte[0]);

        assertAll(
                () -> assertTrue(bothResult.isOk(), () -> "both: " + bothResult.detail()),
                () -> assertTrue(v1Result.isOk(), () -> "signingCertificate only: " + v1Result.detail()),
                () -> assertEquals(TimeStampTokens.SIGNER_UNKNOWN, disagreeingResult.detail(),
                        "the two attributes name different certificates"),
                () -> assertEquals(TimeStampTokens.ATTRIBUTES_MISMATCH, twoV2Result.detail(),
                        "signingCertificateV2 twice"));
    }

    /** A signing certificate attribute of a type whose list of certificate identifiers is empty. */
    private static byte[] signingCertificateNamingNone(String type) {
        return Der.sequence(Der.oid(type), Der.setOf(Der.sequence(Der.sequence())));
    }

    static Stream<Arguments> attributesNamingNoSigner() {
        return Stream.of(
                Arguments.of("no signing certificate attribute", List.of()),
                Arguments.of("signingCertificate with an empty list",
                        List.of(signingCertificateNamingNone(TestTimestampAuthority.SIGNING_CERTIFICATE))),
                Arguments.of("signingCertificateV2 with an empty list",
                        List.of(signingCertificateNamingNone(TestTimestampAuthority.SIGNING_CERTIFICATE_V2))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("attributesNamingNoSigner")
    // the control is the token of shouldEvaluateBothSigningCertificateAttributes that carries signingCertificate
    // alone: the same signer and the same carried certificate, and it verifies
    @DisplayName("GDR-TSA-2: a token whose signed attributes name no signer certificate is SIGNATURE_INVALID (RFC 3161, 2.4.2; RFC 5816, 2.2.1)")
    void shouldRejectTokenNamingNoSignerCertificate(String attributes, List<byte[]> ess) throws Exception {
        var subject = subject();
        byte[] token = TestTimestampAuthority.token(signer, tstInfo(subject), ess,
                List.of(TestTimestampAuthority.certificatesField(signer)));

        var result = provider().verify(subject, token, new byte[0]);

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.SIGNER_UNKNOWN, result);
    }

    @Test
    @DisplayName("GDR-TSA-2: a token without its signer certificate verifies when timestamp.trust holds the signer")
    void shouldFindSignerInTrust() throws Exception {
        var subject = subject();
        byte[] tstInfo = tstInfo(subject);
        byte[] token = authority.token(tstInfo, false);

        var trustingCa = provider().verify(subject, token, new byte[0]);
        var trustingSigner = provider(signer.certificate()).verify(subject, token, new byte[0]);

        assertAll(
                () -> assertEquals(StoreOutcome.SIGNATURE_INVALID, trustingCa.outcome(), "unknown signer"),
                () -> assertEquals(TimeStampTokens.SIGNER_UNKNOWN, trustingCa.detail(), "detail of the unknown signer"),
                () -> assertTrue(trustingSigner.isOk(), () -> "verified: " + trustingSigner.detail()));
    }

    @Test
    @DisplayName("GDR-TSA-2: a truncated token, random octets and no octets are SIGNATURE_INVALID")
    void shouldRejectUnreadableToken() throws Exception {
        var provider = provider();
        var subject = subject();
        byte[] token = obtain(provider, subject);
        byte[] random = new byte[Generators.integers(16, 256).next()];
        new SecureRandom().nextBytes(random);
        List<byte[]> unreadable = List.of(Arrays.copyOf(token, token.length - 7), random, new byte[0]);

        for (byte[] proof : unreadable) {
            var result = provider.verify(subject, proof, new byte[0]);

            assertEquals(StoreOutcome.SIGNATURE_INVALID, result.outcome(), "outcome of an unreadable token");
            assertEquals(TimeStampTokens.UNREADABLE, result.detail(), "detail of an unreadable token");
        }
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                GitTimestampLogMessages.WARN.PROOF_REJECTED.resolveIdentifierString());
    }

    @Test
    @DisplayName("GDR-TSA-2: the log record of a rejected proof names the object id and the outcome")
    void shouldLogRejectedProof() throws Exception {
        var provider = provider();
        var subject = subject();
        byte[] token = obtain(provider, subject());

        provider.verify(subject, token, new byte[0]);

        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                GitTimestampLogMessages.WARN.PROOF_REJECTED.resolveIdentifierString() + ": Rejected the timestamp proof"
                        + " of object " + subject.name() + ": " + StoreOutcome.IMPRINT_MISMATCH);
    }

    // ---------------------------------------------------------------- one test per verification rule

    /**
     * Verifies a token of the EC signer, which carries its certificate, whose signed attributes are the given ones.
     */
    private static StoreResult<Instant> verifyWithAttributes(ObjectId subject, byte[] tstInfo, List<byte[]> attributes)
            throws IOException {
        byte[] token = TestTimestampAuthority.builder(signer, tstInfo)
                .middle(List.of(TestTimestampAuthority.certificatesField(signer)))
                .signedAttributes(attributes)
                .build();
        return provider().verify(subject, token, new byte[0]);
    }

    private static byte[] messageDigestOf(byte[] tstInfo) {
        return TestTimestampAuthority.messageDigestAttribute(TestTimestampAuthority.digest("SHA-256", tstInfo));
    }

    private static byte[] ess() {
        return TestTimestampAuthority.signingCertificateV2(signer);
    }

    @Test
    @DisplayName("GDR-TSA-2: a messageDigest over other octets than the TSTInfo is SIGNATURE_INVALID (RFC 5652, 11.2)")
    void shouldRejectWrongMessageDigest() throws Exception {
        var subject = subject();
        byte[] tstInfo = tstInfo(subject);
        byte[] other = Generators.letterStrings(8, 32).next().getBytes(US_ASCII);

        var result = verifyWithAttributes(subject, tstInfo, List.of(TestTimestampAuthority.contentTypeAttribute(),
                TestTimestampAuthority.messageDigestAttribute(TestTimestampAuthority.digest("SHA-256", other)),
                ess()));

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.ATTRIBUTES_MISMATCH, result);
    }

    @Test
    @DisplayName("GDR-TSA-2: signed attributes without messageDigest are SIGNATURE_INVALID (RFC 5652, 11.2)")
    void shouldRejectMissingMessageDigest() throws Exception {
        var subject = subject();
        byte[] tstInfo = tstInfo(subject);

        var result = verifyWithAttributes(subject, tstInfo,
                List.of(TestTimestampAuthority.contentTypeAttribute(), ess()));

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.ATTRIBUTES_MISMATCH, result);
    }

    @Test
    @DisplayName("GDR-TSA-2: a contentType other than id-ct-TSTInfo is SIGNATURE_INVALID (RFC 5652, 11.1)")
    void shouldRejectWrongContentType() throws Exception {
        var subject = subject();
        byte[] tstInfo = tstInfo(subject);

        var result = verifyWithAttributes(subject, tstInfo, List.of(
                TestTimestampAuthority.attribute(TestTimestampAuthority.CONTENT_TYPE, Der.oid(ID_DATA)),
                messageDigestOf(tstInfo), ess()));

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.ATTRIBUTES_MISMATCH, result);
    }

    @Test
    @DisplayName("GDR-TSA-2: signed attributes without contentType are SIGNATURE_INVALID (RFC 5652, 11.1)")
    void shouldRejectMissingContentType() throws Exception {
        var subject = subject();
        byte[] tstInfo = tstInfo(subject);

        var result = verifyWithAttributes(subject, tstInfo, List.of(messageDigestOf(tstInfo), ess()));

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.ATTRIBUTES_MISMATCH, result);
    }

    @Test
    @DisplayName("GDR-TSA-2: contentType twice or with two values is SIGNATURE_INVALID (RFC 5652, 11.1)")
    void shouldRejectContentTypeNotSingle() throws Exception {
        var subject = subject();
        byte[] tstInfo = tstInfo(subject);
        byte[] contentType = TestTimestampAuthority.contentTypeAttribute();
        // the repeated attribute and the second value are both correct, so only the rule of a single value refuses them
        byte[] twoValues = TestTimestampAuthority.attribute(TestTimestampAuthority.CONTENT_TYPE,
                Der.oid(TimeStampRequests.ID_CT_TST_INFO), Der.oid(TimeStampRequests.ID_CT_TST_INFO));

        var repeated = verifyWithAttributes(subject, tstInfo,
                List.of(contentType, contentType, messageDigestOf(tstInfo), ess()));
        var withTwoValues = verifyWithAttributes(subject, tstInfo, List.of(twoValues, messageDigestOf(tstInfo), ess()));

        assertAll(
                () -> assertEquals(TimeStampTokens.ATTRIBUTES_MISMATCH, repeated.detail(), "contentType twice"),
                () -> assertEquals(TimeStampTokens.ATTRIBUTES_MISMATCH, withTwoValues.detail(),
                        "contentType with two values"),
                () -> assertEquals(StoreOutcome.SIGNATURE_INVALID, withTwoValues.outcome(), "outcome"));
    }

    @Test
    @DisplayName("GDR-TSA-2: messageDigest twice or with two values is SIGNATURE_INVALID (RFC 5652, 11.2)")
    void shouldRejectMessageDigestNotSingle() throws Exception {
        var subject = subject();
        byte[] tstInfo = tstInfo(subject);
        byte[] digest = TestTimestampAuthority.digest("SHA-256", tstInfo);
        byte[] messageDigest = TestTimestampAuthority.messageDigestAttribute(digest);
        byte[] twoValues = TestTimestampAuthority.attribute(TestTimestampAuthority.MESSAGE_DIGEST,
                Der.octetString(digest), Der.octetString(digest));
        byte[] contentType = TestTimestampAuthority.contentTypeAttribute();

        var repeated = verifyWithAttributes(subject, tstInfo, List.of(contentType, messageDigest, messageDigest, ess()));
        var withTwoValues = verifyWithAttributes(subject, tstInfo, List.of(contentType, twoValues, ess()));

        assertAll(
                () -> assertEquals(TimeStampTokens.ATTRIBUTES_MISMATCH, repeated.detail(), "messageDigest twice"),
                () -> assertEquals(TimeStampTokens.ATTRIBUTES_MISMATCH, withTwoValues.detail(),
                        "messageDigest with two values"),
                () -> assertEquals(StoreOutcome.SIGNATURE_INVALID, withTwoValues.outcome(), "outcome"));
    }

    @Test
    @DisplayName("GDR-TSA-2: a SignerInfo without signed attributes is SIGNATURE_INVALID (RFC 5652, 5.3)")
    void shouldRejectMissingSignedAttributes() throws Exception {
        var subject = subject();
        byte[] token = TestTimestampAuthority.builder(signer, tstInfo(subject))
                .middle(List.of(TestTimestampAuthority.certificatesField(signer)))
                .withoutSignedAttributes()
                .build();

        var result = provider().verify(subject, token, new byte[0]);

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.ATTRIBUTES_MISMATCH, result);
    }

    @Test
    @DisplayName("GDR-TSA-2: a token of two signers is SIGNATURE_INVALID, even when both verify (RFC 3161, 2.4.2)")
    void shouldRejectTwoSigners() throws Exception {
        var subject = subject();
        var second = TestCertificates.signer(ca, "second tsa", true);
        byte[] token = TestTimestampAuthority.builder(signer, tstInfo(subject))
                .middle(List.of(TestTimestampAuthority.certificatesField(signer, second)))
                .alsoSignedBy(second)
                .build();

        var result = provider().verify(subject, token, new byte[0]);

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.NOT_ONE_SIGNER, result);
    }

    @Test
    @DisplayName("GDR-TSA-2: SHA-1 or MD5 as digestAlgorithm is SIGNATURE_INVALID (RFC 5754, 2)")
    void shouldRejectWeakDigestAlgorithm() throws Exception {
        var subject = subject();
        byte[] tstInfo = tstInfo(subject);
        var provider = provider();

        for (String weak : List.of(SHA_1, MD5)) {
            byte[] token = TestTimestampAuthority.builder(signer, tstInfo)
                    .middle(List.of(TestTimestampAuthority.certificatesField(signer)))
                    .digestAlgorithm(TestTimestampAuthority.algorithmIdentifier(weak))
                    .build();

            var result = provider.verify(subject, token, new byte[0]);

            assertEquals(StoreOutcome.SIGNATURE_INVALID, result.outcome(), () -> "outcome of " + weak);
            assertEquals(TimeStampTokens.ALGORITHM_UNSUPPORTED, result.detail(), () -> "detail of " + weak);
        }
    }

    @Test
    @DisplayName("GDR-TSA-2: SHA-1 or MD5 signature algorithms are SIGNATURE_INVALID (RFC 5754, 3.2 and 3.3)")
    void shouldRejectWeakSignatureAlgorithm() throws Exception {
        var subject = subject();
        byte[] tstInfo = tstInfo(subject);
        byte[] sha1WithRsa = TestTimestampAuthority.builder(rsaSigner, tstInfo)
                .middle(List.of(TestTimestampAuthority.certificatesField(rsaSigner)))
                .signatureAlgorithm(TestTimestampAuthority.algorithmIdentifier(TestCertificates.SHA1_WITH_RSA,
                        Der.nullValue()), "SHA1withRSA")
                .build();
        byte[] md5WithRsa = TestTimestampAuthority.builder(rsaSigner, tstInfo)
                .middle(List.of(TestTimestampAuthority.certificatesField(rsaSigner)))
                .signatureAlgorithm(TestTimestampAuthority.algorithmIdentifier(TestCertificates.MD5_WITH_RSA,
                        Der.nullValue()), "MD5withRSA")
                .build();
        byte[] ecdsaWithSha1 = TestTimestampAuthority.builder(signer, tstInfo)
                .middle(List.of(TestTimestampAuthority.certificatesField(signer)))
                .signatureAlgorithm(TestTimestampAuthority.algorithmIdentifier(TestCertificates.ECDSA_WITH_SHA1),
                        "SHA1withECDSA")
                .build();

        var sha1WithRsaResult = provider(rsaCa.certificate()).verify(subject, sha1WithRsa, new byte[0]);
        var md5WithRsaResult = provider(rsaCa.certificate()).verify(subject, md5WithRsa, new byte[0]);
        var ecdsaWithSha1Result = provider().verify(subject, ecdsaWithSha1, new byte[0]);

        assertAll(
                () -> assertEquals(TimeStampTokens.ALGORITHM_UNSUPPORTED, sha1WithRsaResult.detail(),
                        "sha1WithRSAEncryption"),
                () -> assertEquals(TimeStampTokens.ALGORITHM_UNSUPPORTED, md5WithRsaResult.detail(),
                        "md5WithRSAEncryption"),
                () -> assertEquals(TimeStampTokens.ALGORITHM_UNSUPPORTED, ecdsaWithSha1Result.detail(),
                        "ecdsa-with-SHA1"),
                () -> assertEquals(StoreOutcome.SIGNATURE_INVALID, ecdsaWithSha1Result.outcome(), "outcome"));
    }

    @Test
    @DisplayName("GDR-TSA-2: a signature algorithm whose hash is not the digest algorithm is SIGNATURE_INVALID")
    void shouldRejectSignatureHashOtherThanDigest() throws Exception {
        var subject = subject();
        // the digest algorithm is SHA-256, the signature is a valid ECDSA with SHA-384 over the signed attributes
        byte[] token = TestTimestampAuthority.builder(signer, tstInfo(subject))
                .middle(List.of(TestTimestampAuthority.certificatesField(signer)))
                .signatureAlgorithm(TestTimestampAuthority.algorithmIdentifier(TestCertificates.ECDSA_WITH_SHA384),
                        "SHA384withECDSA")
                .build();

        var result = provider().verify(subject, token, new byte[0]);

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.ALGORITHM_UNSUPPORTED, result);
    }

    @Test
    @DisplayName("GDR-TSA-2: an extended key usage that is not critical is SIGNATURE_INVALID (RFC 3161, 2.3)")
    void shouldRejectNonCriticalExtendedKeyUsage() throws Exception {
        var subject = subject();
        var nonCritical = TestCertificates.signerWithExtendedKeyUsage(ca, "tsa non-critical", false,
                TestCertificates.ID_KP_TIME_STAMPING);
        byte[] token = TestTimestampAuthority.token(nonCritical, tstInfo(subject), true);

        var result = provider().verify(subject, token, new byte[0]);

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.NOT_TIMESTAMPING, result);
    }

    @Test
    @DisplayName("GDR-TSA-2: an extended key usage with a second purpose is SIGNATURE_INVALID (RFC 3161, 2.3)")
    void shouldRejectSecondExtendedKeyUsagePurpose() throws Exception {
        var subject = subject();
        var twoPurposes = TestCertificates.signerWithExtendedKeyUsage(ca, "tsa two purposes", true,
                TestCertificates.ID_KP_TIME_STAMPING, TestCertificates.ID_KP_SERVER_AUTH);
        byte[] token = TestTimestampAuthority.token(twoPurposes, tstInfo(subject), true);

        var result = provider().verify(subject, token, new byte[0]);

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.NOT_TIMESTAMPING, result);
    }

    @Test
    @DisplayName("GDR-TSA-2: an RSA token verifies under rsaEncryption with SHA-256, SHA-384 and SHA-512 (RFC 5754, 3.2)")
    void shouldVerifyRsaEncryptionTokens() throws Exception {
        var subject = subject();
        byte[] tstInfo = tstInfo(subject);
        var provider = provider(rsaCa.certificate());

        for (String hash : HASHES) {
            byte[] token = TestTimestampAuthority.builder(rsaSigner, tstInfo)
                    .middle(List.of(TestTimestampAuthority.certificatesField(rsaSigner)))
                    .hash(hash)
                    .signatureAlgorithm(TestTimestampAuthority.algorithmIdentifier(TestCertificates.RSA_ENCRYPTION,
                            Der.nullValue()), hash.replace("-", "") + "withRSA")
                    .build();

            var result = provider.verify(subject, token, new byte[0]);

            assertTrue(result.isOk(), () -> "rsaEncryption with " + hash + ": " + result.detail());
        }
    }

    @Test
    @DisplayName("GDR-TSA-2: an RSA token verifies under sha256-, sha384- and sha512WithRSAEncryption (RFC 5754, 3.2)")
    void shouldVerifyShaWithRsaTokens() throws Exception {
        var subject = subject();
        byte[] tstInfo = tstInfo(subject);
        var provider = provider(rsaCa.certificate());

        for (String hash : HASHES) {
            byte[] token = TestTimestampAuthority.builder(rsaSigner, tstInfo)
                    .middle(List.of(TestTimestampAuthority.certificatesField(rsaSigner)))
                    .hash(hash)
                    .build();

            var result = provider.verify(subject, token, new byte[0]);

            assertTrue(result.isOk(), () -> "the signature algorithm of " + hash + ": " + result.detail());
        }
    }

    @Test
    @DisplayName("GDR-TSA-2: a sid by subject key identifier names the signer; another key identifier names none")
    void shouldIdentifySignerBySubjectKeyIdentifier() throws Exception {
        var subject = subject();
        byte[] tstInfo = tstInfo(subject);
        var identifiers = GitGenerators.distinctTexts();
        byte[] keyIdentifier = identifiers.next().getBytes(US_ASCII);
        byte[] otherKeyIdentifier = identifiers.next().getBytes(US_ASCII);
        var byKeyIdentifier = TestCertificates.signerWithKeyIdentifier(ca, "tsa by key identifier", keyIdentifier);
        List<byte[]> middle = List.of(TestTimestampAuthority.certificatesField(byKeyIdentifier));
        byte[] matching = TestTimestampAuthority.builder(byKeyIdentifier, tstInfo).middle(middle)
                .sidKeyIdentifier(keyIdentifier).build();
        byte[] other = TestTimestampAuthority.builder(byKeyIdentifier, tstInfo).middle(middle)
                .sidKeyIdentifier(otherKeyIdentifier).build();
        var provider = provider();

        var matchingResult = provider.verify(subject, matching, new byte[0]);
        var otherResult = provider.verify(subject, other, new byte[0]);

        assertAll(
                () -> assertTrue(matchingResult.isOk(), () -> "the subject key identifier: " + matchingResult.detail()),
                () -> assertEquals(StoreOutcome.SIGNATURE_INVALID, otherResult.outcome(), "another key identifier"),
                () -> assertEquals(TimeStampTokens.SIGNER_UNKNOWN, otherResult.detail(),
                        "detail of another key identifier"));
    }

    @Test
    @DisplayName("GDR-TSA-2: a subject key identifier extension that holds no key identifier names no signer")
    void shouldNotIdentifySignerByMalformedKeyIdentifierExtension() throws Exception {
        var subject = subject();
        byte[] tstInfo = tstInfo(subject);
        byte[] keyIdentifier = GitGenerators.distinctTexts().next().getBytes(US_ASCII);
        // RFC 5280, 4.2.1.2: the extension value is the KeyIdentifier, an OCTET STRING; this one is a NULL. The
        // extension is not critical, so the JDK reads the certificate and keeps the value as it is (OpenJDK 25.0.3)
        var malformed = TestCertificates.signerWithKeyIdentifierExtension(ca, "tsa with a malformed key identifier",
                Der.nullValue());
        byte[] token = TestTimestampAuthority.builder(malformed, tstInfo)
                .middle(List.of(TestTimestampAuthority.certificatesField(malformed)))
                .sidKeyIdentifier(keyIdentifier).build();

        var result = provider().verify(subject, token, new byte[0]);

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.SIGNER_UNKNOWN, result);
    }

    @Test
    @DisplayName("GDR-TSA-2: a certificates field holding a SEQUENCE that is no certificate makes the token unreadable")
    void shouldRejectUnreadableCarriedCertificate() throws Exception {
        var subject = subject();
        // RFC 5652, 10.2.3: the plain Certificate of CertificateChoices is a SEQUENCE; this one holds an INTEGER alone
        byte[] certificates = Der.tlv(Der.contextConstructed(0),
                Der.concat(signer.certificate().getEncoded(), Der.sequence(Der.integer(1))));
        byte[] token = TestTimestampAuthority.builder(signer, tstInfo(subject)).middle(List.of(certificates)).build();

        var result = provider().verify(subject, token, new byte[0]);

        assertAll(
                () -> assertFalse(result.isOk(), "the token is not verified"),
                () -> assertEquals(TimeStampTokens.UNREADABLE, result.detail(), "detail of an unreadable token"));
    }

    @Test
    @DisplayName("GDR-TSA-2: a signature algorithm the signer's key does not fit is SIGNATURE_INVALID")
    void shouldRejectSignatureAlgorithmTheKeyDoesNotFit() throws Exception {
        var subject = subject();
        // the signer holds an EC key and signs with ECDSA; the token names sha256WithRSAEncryption, whose JCA
        // Signature refuses an EC key with an InvalidKeyException (OpenJDK 25.0.3)
        byte[] token = TestTimestampAuthority.builder(signer, tstInfo(subject))
                .middle(List.of(TestTimestampAuthority.certificatesField(signer)))
                .signatureAlgorithm(TestTimestampAuthority.algorithmIdentifier(TestCertificates.SHA256_WITH_RSA,
                        Der.nullValue()), TestCertificates.SIGNATURE_ALGORITHM)
                .build();

        var result = provider().verify(subject, token, new byte[0]);

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.SIGNATURE_MISMATCH, result);
    }

    // ---------------------------------------------------------------- key size of a directly trusted signer

    /**
     * Tells whether {@code jdk.certpath.disabledAlgorithms} of this JVM disables an RSA key of a given size for every
     * use, by an entry {@code RSA keySize < n} or {@code RSA keySize <= n} without a further constraint. The default of
     * OpenJDK is {@code RSA keySize < 1024} (checked in the {@code conf/security/java.security} of Temurin 25.0.3).
     */
    private static boolean disablesRsaKeySize(int bits) {
        String disabled = Security.getProperty("jdk.certpath.disabledAlgorithms");
        if (disabled == null) {
            return false;
        }
        for (String entry : disabled.split(",")) {
            Matcher constraint = RSA_KEY_SIZE_CONSTRAINT.matcher(entry.trim());
            if (constraint.matches()) {
                int limit = Integer.parseInt(constraint.group(2));
                if ("<".equals(constraint.group(1)) ? bits < limit : bits <= limit) {
                    return true;
                }
            }
        }
        return false;
    }

    @Test
    @DisplayName("GDR-TSA-2: a signer with a disabled RSA key size is UNTRUSTED, trusted directly as through a path")
    void shouldRejectDisabledKeySizeTrustedDirectly() throws Exception {
        assumeTrue(disablesRsaKeySize(WEAK_RSA_KEY_SIZE),
                "jdk.certpath.disabledAlgorithms of this JVM does not disable an RSA key of " + WEAK_RSA_KEY_SIZE
                        + " bits");
        var subject = subject();
        var selfSigned = TestCertificates.selfSignedRsaSigner("weak self-signed tsa", WEAK_RSA_KEY_SIZE);
        var belowCa = TestCertificates.rsaSigner(rsaCa, "weak tsa below ca", WEAK_RSA_KEY_SIZE);
        byte[] direct = TestTimestampAuthority.token(selfSigned, tstInfo(subject), true);
        byte[] throughPath = TestTimestampAuthority.token(belowCa, tstInfo(subject), true);

        var directResult = provider(selfSigned.certificate()).verify(subject, direct, new byte[0]);
        var pathResult = provider(rsaCa.certificate()).verify(subject, throughPath, new byte[0]);

        assertAll(
                () -> assertEquals(StoreOutcome.SIGNATURE_INVALID, directResult.outcome(), "trusted directly"),
                () -> assertEquals(TimeStampTokens.UNTRUSTED, directResult.detail(), "detail of the direct trust"),
                () -> assertEquals(StoreOutcome.SIGNATURE_INVALID, pathResult.outcome(), "through a path"),
                () -> assertEquals(TimeStampTokens.UNTRUSTED, pathResult.detail(), "detail of the path"));
    }

    @Test
    @DisplayName("GDR-TSA-2: a directly trusted signer verifies, self-signed with an allowed key or issued by a CA")
    void shouldVerifyDirectlyTrustedSigners() throws Exception {
        var subject = subject();
        var selfSigned = TestCertificates.selfSignedSigner("self-signed tsa");
        var selfSignedRsa = TestCertificates.selfSignedRsaSigner("self-signed rsa tsa", TestCertificates.RSA_KEY_SIZE);
        byte[] selfSignedToken = TestTimestampAuthority.token(selfSigned, tstInfo(subject), true);
        byte[] selfSignedRsaToken = TestTimestampAuthority.token(selfSignedRsa, tstInfo(subject), true);
        byte[] caIssuedToken = TestTimestampAuthority.token(signer, tstInfo(subject), true);

        var selfSignedResult = provider(selfSigned.certificate()).verify(subject, selfSignedToken, new byte[0]);
        var selfSignedRsaResult = provider(selfSignedRsa.certificate()).verify(subject, selfSignedRsaToken,
                new byte[0]);
        var caIssuedResult = provider(signer.certificate()).verify(subject, caIssuedToken, new byte[0]);

        assertAll(
                () -> assertTrue(selfSignedResult.isOk(), () -> "self-signed EC: " + selfSignedResult.detail()),
                () -> assertTrue(selfSignedRsaResult.isOk(), () -> "self-signed RSA: " + selfSignedRsaResult.detail()),
                () -> assertTrue(caIssuedResult.isOk(), () -> "issued by a CA: " + caIssuedResult.detail()));
    }

    @Test
    @DisplayName("GDR-TSA-2: a directly trusted signer issued by a CA is UNTRUSTED for a time outside its validity")
    void shouldRejectDirectlyTrustedSignerOutsideItsValidity() throws Exception {
        var subject = subject();
        // the token states a time long before the certificate of the fixture was issued
        var before = Instant.parse("2001-01-01T00:00:00Z");
        byte[] tstInfo = Der.sequence(Der.integer(1), Der.oid(TestTimestampAuthority.POLICY),
                TimeStampRequests.messageImprint(TimeStampRequests.imprint(subject)), Der.integer(1),
                Der.generalizedTime(before));
        byte[] early = TestTimestampAuthority.token(signer, tstInfo, true);
        byte[] current = TestTimestampAuthority.token(signer, tstInfo(subject), true);
        var provider = provider(signer.certificate());

        var earlyResult = provider.verify(subject, early, new byte[0]);
        var currentResult = provider.verify(subject, current, new byte[0]);

        assertAll(
                () -> assertTrue(signer.certificate().getNotBefore().toInstant().isAfter(before),
                        "the premise: the stated time is before the validity of the certificate"),
                () -> assertTrue(currentResult.isOk(), () -> "the control, a current time: " + currentResult.detail()),
                () -> assertEquals(StoreOutcome.SIGNATURE_INVALID, earlyResult.outcome(), "outcome"),
                () -> assertEquals(TimeStampTokens.UNTRUSTED, earlyResult.detail(), "detail"));
    }

    @Test
    @DisplayName("GDR-TSA-2: a self-issued signer of timestamp.trust whose signature fails under its own key is UNTRUSTED")
    void shouldRejectSelfIssuedSignerWithForeignSignature() throws Exception {
        var subject = subject();
        var forged = TestCertificates.selfIssuedSignerSignedByOtherKey("self-issued tsa signed by another key");
        byte[] token = TestTimestampAuthority.token(forged, tstInfo(subject), true);

        var result = provider(forged.certificate()).verify(subject, token, new byte[0]);

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.UNTRUSTED, result);
    }

    // ---------------------------------------------------------------- tsa of the TSTInfo

    /** A {@code TSTInfo} about the subject that carries the optional {@code tsa}, which follows {@code genTime}. */
    private static byte[] tstInfoWithTsa(ObjectId subject, byte[] generalName) {
        return Der.sequence(Der.integer(1), Der.oid(TestTimestampAuthority.POLICY),
                TimeStampRequests.messageImprint(TimeStampRequests.imprint(subject)), Der.integer(1),
                Der.generalizedTime(Instant.now()), TestTimestampAuthority.tsa(generalName));
    }

    @Test
    @DisplayName("GDR-TSA-2: a tsa naming the signer's subject or dNSName, or no tsa, verifies (RFC 3161, 2.4.2)")
    void shouldVerifyTsaNamingSigner() throws Exception {
        var subject = subject();
        var named = TestCertificates.signerWithDnsName(ca, TSA_COMMON_NAME, TSA_DNS_NAME);
        Map<String, byte[]> tsaForms = Map.of(
                "the subject DN", TestTimestampAuthority.directoryName(TestCertificates.name(named)),
                "the subject DN as PrintableString", TestTimestampAuthority.directoryName(
                        name(PRINTABLE_STRING, TSA_COMMON_NAME)),
                "the dNSName", TestTimestampAuthority.dnsName(TSA_DNS_NAME),
                "the dNSName in upper case", TestTimestampAuthority.dnsName(TSA_DNS_NAME.toUpperCase(Locale.ROOT)));
        var provider = provider();

        for (var form : tsaForms.entrySet()) {
            byte[] token = TestTimestampAuthority.token(named, tstInfoWithTsa(subject, form.getValue()), true);

            var result = provider.verify(subject, token, new byte[0]);

            assertTrue(result.isOk(), () -> "tsa naming " + form.getKey() + ": " + result.detail());
        }
        var withoutTsa = provider.verify(subject, TestTimestampAuthority.token(named, tstInfo(subject), true),
                new byte[0]);
        assertTrue(withoutTsa.isOk(), () -> "no tsa: " + withoutTsa.detail());
    }

    @Test
    @DisplayName("GDR-TSA-2: a tsa naming another DN or another DNS name is TSA_NAME_MISMATCH (RFC 3161, 2.4.2)")
    void shouldRejectTsaNamingAnother() throws Exception {
        var subject = subject();
        var named = TestCertificates.signerWithDnsName(ca, TSA_COMMON_NAME, TSA_DNS_NAME);
        // the subject of another signer of the same CA, and a DNS name the signer does not carry
        byte[] otherDn = TestTimestampAuthority.directoryName(TestCertificates.name(signer));
        byte[] otherDns = TestTimestampAuthority.dnsName(OTHER_DNS_NAME);
        var provider = provider();

        var otherDnResult = provider.verify(subject,
                TestTimestampAuthority.token(named, tstInfoWithTsa(subject, otherDn), true), new byte[0]);
        var otherDnsResult = provider.verify(subject,
                TestTimestampAuthority.token(named, tstInfoWithTsa(subject, otherDns), true), new byte[0]);

        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.TSA_NAME_MISMATCH, otherDnResult);
        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.TSA_NAME_MISMATCH, otherDnsResult);
        // GDR-NFR-3: the name the token carries is a value of the token, rendered in no log record
        assertFalse(logTexts().stream().anyMatch(text -> text.contains(OTHER_DNS_NAME)),
                () -> "log records without the tsa: " + logTexts());
    }

    /** The {@code iPAddress} of the signer with alternative names, of the block reserved for documentation (RFC 5737). */
    private static byte[] tsaIpv4() {
        return new byte[]{(byte) 192, 0, 2, 1};
    }

    /** The IPv6 {@code iPAddress} of that signer, of the prefix reserved for documentation (RFC 3849). */
    private static byte[] tsaIpv6() {
        byte[] address = new byte[16];
        address[0] = 0x20;
        address[1] = 0x01;
        address[2] = 0x0D;
        address[3] = (byte) 0xB8;
        address[15] = 1;
        return address;
    }

    /** Returns the ASCII octets of a text whose first octet is replaced by one outside ASCII. */
    private static byte[] withNonAscii(String text) {
        byte[] octets = text.getBytes(US_ASCII);
        octets[0] = NON_ASCII;
        return octets;
    }

    private static byte[] concat(byte[] first, byte[] second) {
        byte[] joined = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, joined, first.length, second.length);
        return joined;
    }

    /**
     * A signer whose subject alternative names hold one of each primitive form the verification compares, and a
     * {@code directoryName} of another subject (RFC 5280, 4.2.1.6).
     */
    private static TestCertificates.Issued signerWithPrimitiveNames() {
        return TestCertificates.signerWithAlternativeNames(ca, "tsa with primitive names",
                TestTimestampAuthority.rfc822Name(TSA_MAILBOX),
                TestTimestampAuthority.dnsName(TSA_DNS_NAME),
                TestTimestampAuthority.uniformResourceIdentifier(TSA_URI),
                TestTimestampAuthority.ipAddress(tsaIpv4()),
                TestTimestampAuthority.ipAddress(tsaIpv6()),
                TestTimestampAuthority.registeredId(TSA_REGISTERED_ID),
                TestTimestampAuthority.directoryName(TestCertificates.name(signer)));
    }

    /** Verifies a token of a signer, which carries its certificate, whose {@code tsa} is a given name. */
    private static StoreResult<Instant> verifyTsa(Rfc3161AnchorProvider provider, TestCertificates.Issued named,
            byte[] generalName) {
        var subject = subject();
        return provider.verify(subject, TestTimestampAuthority.token(named, tstInfoWithTsa(subject, generalName), true),
                new byte[0]);
    }

    @Test
    @DisplayName("GDR-TSA-2: a tsa equal to an rfc822Name, URI, IPv4, IPv6 or registeredID of the signer verifies")
    void shouldVerifyTsaNamingAlternativeName() throws Exception {
        var named = signerWithPrimitiveNames();
        Map<String, byte[]> tsaForms = Map.of(
                "the rfc822Name", TestTimestampAuthority.rfc822Name(TSA_MAILBOX),
                "the uniformResourceIdentifier", TestTimestampAuthority.uniformResourceIdentifier(TSA_URI),
                "the iPAddress of four octets", TestTimestampAuthority.ipAddress(tsaIpv4()),
                "the iPAddress of sixteen octets", TestTimestampAuthority.ipAddress(tsaIpv6()),
                "the registeredID", TestTimestampAuthority.registeredId(TSA_REGISTERED_ID));
        var provider = provider();

        for (var form : tsaForms.entrySet()) {
            var result = verifyTsa(provider, named, form.getValue());

            assertTrue(result.isOk(), () -> "tsa naming " + form.getKey() + ": " + result.detail());
        }
    }

    @Test
    @DisplayName("GDR-TSA-2: a tsa of another value, of no IA5String, or that cannot be read is TSA_NAME_MISMATCH")
    void shouldRejectTsaNamingAnotherAlternativeName() throws Exception {
        var named = signerWithPrimitiveNames();
        byte[] subjectName = TestCertificates.name(named);
        byte[] otherIpv6 = tsaIpv6();
        otherIpv6[15] = 2;
        Map<String, byte[]> tsaForms = Map.ofEntries(
                Map.entry("another rfc822Name", TestTimestampAuthority.rfc822Name(OTHER_MAILBOX)),
                Map.entry("an rfc822Name with an octet outside ASCII",
                        TestTimestampAuthority.primitiveName(1, withNonAscii(TSA_MAILBOX))),
                Map.entry("a dNSName with an octet outside ASCII",
                        TestTimestampAuthority.primitiveName(2, withNonAscii(TSA_DNS_NAME))),
                Map.entry("another uniformResourceIdentifier", TestTimestampAuthority.uniformResourceIdentifier(OTHER_URI)),
                Map.entry("another iPAddress of four octets",
                        TestTimestampAuthority.ipAddress(new byte[]{(byte) 192, 0, 2, 2})),
                Map.entry("another iPAddress of sixteen octets", TestTimestampAuthority.ipAddress(otherIpv6)),
                Map.entry("an iPAddress of five octets",
                        TestTimestampAuthority.ipAddress(Arrays.copyOf(tsaIpv4(), 5))),
                Map.entry("another registeredID", TestTimestampAuthority.registeredId(OTHER_REGISTERED_ID)),
                Map.entry("a registeredID without content", TestTimestampAuthority.primitiveName(8, new byte[0])),
                Map.entry("a directoryName in the primitive form",
                        TestTimestampAuthority.primitiveName(4, TestCertificates.name(signer))),
                Map.entry("a directoryName that is no Name",
                        TestTimestampAuthority.directoryName(Der.sequence(Der.integer(1)))),
                Map.entry("a directoryName of two names",
                        TestTimestampAuthority.constructedName(4, concat(subjectName, subjectName))));
        var provider = provider();

        for (var form : tsaForms.entrySet()) {
            var result = verifyTsa(provider, named, form.getValue());

            assertEquals(StoreOutcome.SIGNATURE_INVALID, result.outcome(), () -> "outcome of " + form.getKey());
            assertEquals(TimeStampTokens.TSA_NAME_MISMATCH, result.detail(), () -> "detail of " + form.getKey());
        }
        // a signer without the subject alternative name extension carries no name of any other form
        var withoutAlternativeNames = verifyTsa(provider, signer, TestTimestampAuthority.dnsName(TSA_DNS_NAME));
        assertRejected(StoreOutcome.SIGNATURE_INVALID, TimeStampTokens.TSA_NAME_MISMATCH, withoutAlternativeNames);
        // GDR-NFR-3: the names the tokens carry are values of the tokens, rendered in no log record
        assertFalse(logTexts().stream().anyMatch(text -> text.contains(OTHER_MAILBOX) || text.contains(OTHER_URI)
                || text.contains(OTHER_REGISTERED_ID)), () -> "log records without the tsa: " + logTexts());
    }

    @Test
    @DisplayName("GDR-TSA-2: a tsa of the otherName or x400Address of the signer verifies, another value does not")
    void shouldCompareConstructedTsaForms() throws Exception {
        byte[] otherName = TestTimestampAuthority.otherName(OTHER_NAME_TYPE, TSA_OTHER_NAME);
        byte[] x400Address = TestTimestampAuthority.x400Address(TSA_X400_ADDRESS);
        var named = TestCertificates.signerWithAlternativeNames(ca, "tsa with constructed names", otherName,
                x400Address);
        Map<String, byte[]> mismatching = Map.of(
                "an otherName of another value",
                TestTimestampAuthority.otherName(OTHER_NAME_TYPE, OTHER_CONSTRUCTED_VALUE),
                "an otherName of another type", TestTimestampAuthority.otherName(OTHER_OTHER_NAME_TYPE, TSA_OTHER_NAME),
                "an x400Address of another value", TestTimestampAuthority.x400Address(OTHER_CONSTRUCTED_VALUE),
                "an ediPartyName the signer does not carry",
                TestTimestampAuthority.constructedName(5, Der.utf8String(TSA_OTHER_NAME)));
        var provider = provider();

        var otherNameResult = verifyTsa(provider, named, otherName);
        var x400AddressResult = verifyTsa(provider, named, x400Address);

        assertAll(
                () -> assertTrue(otherNameResult.isOk(), () -> "the otherName: " + otherNameResult.detail()),
                () -> assertTrue(x400AddressResult.isOk(), () -> "the x400Address: " + x400AddressResult.detail()));
        for (var form : mismatching.entrySet()) {
            var result = verifyTsa(provider, named, form.getValue());

            assertEquals(StoreOutcome.SIGNATURE_INVALID, result.outcome(), () -> "outcome of " + form.getKey());
            assertEquals(TimeStampTokens.TSA_NAME_MISMATCH, result.detail(), () -> "detail of " + form.getKey());
        }
    }

    /** Verifies a token of a signer, without its certificate, against the one trusted certificate given. */
    private static StoreResult<TimeStampRequests.TstInfo> verifyTsaTrusting(X509Certificate trusted,
            TestCertificates.Issued by, byte[] generalName) {
        byte[] token = TestTimestampAuthority.token(by, tstInfoWithTsa(subject(), generalName), false);
        return TimeStampTokens.verify(token, List.of(trusted));
    }

    @Test
    @DisplayName("GDR-TSA-2: subject alternative names that cannot be parsed name no tsa, the subject still does")
    void shouldRejectTsaWhenAlternativeNamesUnparseable() {
        var named = TestCertificates.signer(ca, "tsa with unparseable names", true);
        X509Certificate unparseable = TestCertificates.withUnparseableAlternativeNames(named.certificate());

        var bySubject = verifyTsaTrusting(unparseable, named,
                TestTimestampAuthority.directoryName(TestCertificates.name(named)));
        var byDnsName = verifyTsaTrusting(unparseable, named, TestTimestampAuthority.dnsName(TSA_DNS_NAME));

        assertAll(
                () -> assertTrue(bySubject.isOk(), () -> "the subject: " + bySubject.detail()),
                () -> assertEquals(StoreOutcome.SIGNATURE_INVALID, byDnsName.outcome(), "outcome of the dNSName"),
                () -> assertEquals(TimeStampTokens.TSA_NAME_MISMATCH, byDnsName.detail(), "detail of the dNSName"));
    }

    @Test
    @DisplayName("GDR-TSA-2: a subjectAltName extension Der cannot read names no tsa, even when the platform renders it")
    void shouldRejectTsaWhenAlternativeNameExtensionUnreadable() {
        var named = TestCertificates.signerWithDnsName(ca, "tsa with an unreadable extension", TSA_DNS_NAME);
        byte[] dnsName = TestTimestampAuthority.dnsName(TSA_DNS_NAME);
        // the extnValue holds a SEQUENCE that announces five octets and carries one; the platform still renders the
        // names of the certificate, so only the pre-check with Der decides
        X509Certificate unreadable = TestCertificates.withAlternativeNameExtension(named.certificate(),
                Der.octetString(new byte[]{0x30, 0x05, 0x01}));

        var control = verifyTsaTrusting(named.certificate(), named, dnsName);
        var result = verifyTsaTrusting(unreadable, named, dnsName);

        assertAll(
                () -> assertTrue(control.isOk(), () -> "the dNSName of the readable certificate: " + control.detail()),
                () -> assertEquals(StoreOutcome.SIGNATURE_INVALID, result.outcome(), "outcome of the unreadable one"),
                () -> assertEquals(TimeStampTokens.TSA_NAME_MISMATCH, result.detail(),
                        "detail of the unreadable one"));
    }

    @Test
    @DisplayName("GDR-TSA-2: a subject alternative name of an unknown type or a malformed entry names no tsa")
    void shouldSkipMalformedAlternativeNames() {
        var named = TestCertificates.signer(ca, "tsa behind a view", true);
        byte[] octets = TSA_DNS_NAME.getBytes(US_ASCII);
        // entries no parsed certificate yields: a type outside 0 to 8, a short entry, a type that is no Integer, a
        // value of the wrong class for its type, and an encoded value that is no DER
        List<List<?>> malformed = List.of(
                List.of(-1, TSA_DNS_NAME),
                List.of(9, TSA_DNS_NAME),
                List.of(2),
                List.of("2", TSA_DNS_NAME),
                List.of(0, new byte[]{1}),
                List.of(0, TSA_OTHER_NAME),
                List.of(1, octets),
                List.of(2, octets),
                List.of(6, octets),
                List.of(7, octets),
                List.of(8, octets));
        List<List<?>> withDnsNameLast = new ArrayList<>(malformed);
        withDnsNameLast.add(List.of(2, TSA_DNS_NAME));
        X509Certificate malformedOnly = TestCertificates.withAlternativeNames(named.certificate(), malformed);
        X509Certificate dnsNameLast = TestCertificates.withAlternativeNames(named.certificate(), withDnsNameLast);
        Map<String, byte[]> tsaForms = Map.of(
                "a dNSName", TestTimestampAuthority.dnsName(TSA_DNS_NAME),
                "an rfc822Name", TestTimestampAuthority.rfc822Name(TSA_MAILBOX),
                "a uniformResourceIdentifier", TestTimestampAuthority.uniformResourceIdentifier(TSA_URI),
                "an iPAddress", TestTimestampAuthority.ipAddress(tsaIpv4()),
                "a registeredID", TestTimestampAuthority.registeredId(TSA_REGISTERED_ID),
                "an otherName", TestTimestampAuthority.otherName(OTHER_NAME_TYPE, TSA_OTHER_NAME));

        for (var form : tsaForms.entrySet()) {
            var result = verifyTsaTrusting(malformedOnly, named, form.getValue());

            assertEquals(StoreOutcome.SIGNATURE_INVALID, result.outcome(), () -> "outcome of " + form.getKey());
            assertEquals(TimeStampTokens.TSA_NAME_MISMATCH, result.detail(), () -> "detail of " + form.getKey());
        }
        var afterMalformed = verifyTsaTrusting(dnsNameLast, named, TestTimestampAuthority.dnsName(TSA_DNS_NAME));
        assertTrue(afterMalformed.isOk(), () -> "the dNSName after the malformed entries: " + afterMalformed.detail());
    }

    @Test
    @DisplayName("GDR-TSA-2: an empty directoryName names no signer, not even one whose subject is empty")
    void shouldRejectEmptyDirectoryName() {
        // RFC 5280, 4.1.2.6: a subject named only in its alternative names has the empty Name as subject
        var emptySubject = TestCertificates.signerWithEmptySubject(ca, TestTimestampAuthority.dnsName(TSA_DNS_NAME));

        var byEmptyName = verifyTsaTrusting(emptySubject.certificate(), emptySubject,
                TestTimestampAuthority.directoryName(Der.sequence()));
        var byDnsName = verifyTsaTrusting(emptySubject.certificate(), emptySubject,
                TestTimestampAuthority.dnsName(TSA_DNS_NAME));

        assertAll(
                () -> assertEquals(StoreOutcome.SIGNATURE_INVALID, byEmptyName.outcome(), "outcome of the empty name"),
                () -> assertEquals(TimeStampTokens.TSA_NAME_MISMATCH, byEmptyName.detail(), "detail of the empty name"),
                () -> assertTrue(byDnsName.isOk(), () -> "the dNSName of the signer: " + byDnsName.detail()));
    }

    /** The 32 octets of an IPv6 {@code iPAddress} with a network mask whose one bits are not contiguous. */
    private static byte[] ipv6WithBrokenMask() {
        byte[] octets = Arrays.copyOf(tsaIpv6(), 32);
        for (int index = 16; index < 32; index += 2) {
            octets[index] = (byte) 0xFF;
        }
        return octets;
    }

    @Test
    @DisplayName("GDR-TSA-2: alternative names the platform cannot render name nothing: the token is SIGNATURE_INVALID")
    void shouldRejectWhenAlternativeNamesUnrenderable() {
        var untrustedCa = TestCertificates.ca("untrusted ca of an unrenderable name");
        byte[] brokenMask = TestTimestampAuthority.ipAddress(ipv6WithBrokenMask());
        byte[] dnsName = TestTimestampAuthority.dnsName(TSA_DNS_NAME);
        // the certificate parser accepts the entry; OpenJDK 25 cannot render it (IPAddressName.getName checks the
        // mask of an address of 32 octets, see TimeStampTokens.renderableAlternativeNames). How a platform renders the
        // name is not asserted here: the module's result below holds on every JDK, whether it renders the name or not
        var named = TestCertificates.signerWithAlternativeNames(untrustedCa, "tsa with a broken mask", brokenMask,
                dnsName);
        byte[] token = TestTimestampAuthority.token(named, tstInfoWithTsa(subject(), dnsName), true);
        var trust = List.of(ca.certificate());

        // the alternative names are read with Der before the platform renders them, so the unchecked exception is never
        // raised; the check of the tsa runs before the certification path, so a signer under a CA outside
        // timestamp.trust reaches it
        var result = TimeStampTokens.verify(token, trust);

        // control: the same CA, the same dNSName and the same tsa, with a contiguous mask the platform renders. The name
        // check passes and the token is stopped at the certification path, so the mismatch above comes from the
        // unrenderable names and from nothing else
        byte[] contiguousMask = Arrays.copyOf(tsaIpv6(), 32);
        Arrays.fill(contiguousMask, 16, 24, (byte) 0xFF);
        var renderable = TestCertificates.signerWithAlternativeNames(untrustedCa, "tsa with a contiguous mask",
                TestTimestampAuthority.ipAddress(contiguousMask), dnsName);
        var control = TimeStampTokens.verify(
                TestTimestampAuthority.token(renderable, tstInfoWithTsa(subject(), dnsName), true), trust);

        assertAll(
                () -> assertEquals(StoreOutcome.SIGNATURE_INVALID, result.outcome(), "a result, no exception"),
                () -> assertEquals(TimeStampTokens.TSA_NAME_MISMATCH, result.detail(),
                        "the unrenderable names name nothing, the dNSName among them included"),
                () -> assertEquals(TimeStampTokens.UNTRUSTED, control.detail(),
                        "the control passes the name check and stops at the path"));
    }

    @Test
    @DisplayName("GDR-TSA-2: an iPAddress with a contiguous mask is rendered and the dNSName beside it still names the signer")
    void shouldAcceptContiguousMaskBesideTsaName() {
        byte[] masked = Arrays.copyOf(tsaIpv6(), 32);
        Arrays.fill(masked, 16, 24, (byte) 0xFF);
        byte[] dnsName = TestTimestampAuthority.dnsName(TSA_DNS_NAME);
        var named = TestCertificates.signerWithAlternativeNames(ca, "tsa with a contiguous mask",
                TestTimestampAuthority.ipAddress(masked), dnsName);

        var result = verifyTsaTrusting(named.certificate(), named, dnsName);

        assertTrue(result.isOk(), () -> "the dNSName of the signer: " + result.detail());
    }

    @Test
    @DisplayName("GDR-TSA-2: a large tsa is read once and compared against many alternative names")
    void shouldCompareLargeTsaAgainstManyAlternativeNames() {
        List<byte[]> names = new ArrayList<>();
        for (int index = 0; index < 200; index++) {
            names.add(TestTimestampAuthority.dnsName("tsa" + index + ".example.org"));
        }
        names.add(TestTimestampAuthority.dnsName(TSA_DNS_NAME));
        var named = TestCertificates.signerWithAlternativeNames(ca, "tsa with many names",
                names.toArray(byte[][]::new));
        // a DNS name of 200 KiB, within the bound of a proof, that is none of the names of the signer
        String large = "a".repeat(200 * 1024) + ".example.org";

        var mismatch = assertTimeout(Duration.ofMinutes(1),
                () -> verifyTsaTrusting(named.certificate(), named, TestTimestampAuthority.dnsName(large)));
        var match = assertTimeout(Duration.ofMinutes(1),
                () -> verifyTsaTrusting(named.certificate(), named, TestTimestampAuthority.dnsName(TSA_DNS_NAME)));

        assertAll(
                () -> assertEquals(TimeStampTokens.TSA_NAME_MISMATCH, mismatch.detail(), "the large name"),
                () -> assertTrue(match.isOk(), () -> "the last name: " + match.detail()));
    }

    @Test
    @DisplayName("GDR-TSA-2: an rfc822Name matches by exact local-part and host-part of any case (RFC 5280, 7.5)")
    void shouldCompareMailboxHostWithoutCase() {
        var named = TestCertificates.signerWithAlternativeNames(ca, "tsa with mailboxes",
                TestTimestampAuthority.rfc822Name(TSA_MAILBOX), TestTimestampAuthority.rfc822Name(TSA_MAIL_DOMAIN));
        List<String> matching = List.of(TSA_MAILBOX, "tsa@EXAMPLE.ORG", "tsa@Example.Org", TSA_MAIL_DOMAIN);
        List<String> mismatching = List.of("TSA@example.org", "tsa@example.com", "tsa@example.org.", "tsa",
                "EXAMPLE.NET", OTHER_MAILBOX);

        for (String mailbox : matching) {
            var result = verifyTsaTrusting(named.certificate(), named, TestTimestampAuthority.rfc822Name(mailbox));

            assertTrue(result.isOk(), () -> "the rfc822Name " + mailbox + ": " + result.detail());
        }
        for (String mailbox : mismatching) {
            var result = verifyTsaTrusting(named.certificate(), named, TestTimestampAuthority.rfc822Name(mailbox));

            assertEquals(TimeStampTokens.TSA_NAME_MISMATCH, result.detail(), () -> "the rfc822Name " + mailbox);
        }
    }

    @Test
    @DisplayName("GDR-TSA-2: a URI matches by scheme and host of any case and the rest exactly (RFC 3986, 6.2.2.1)")
    void shouldCompareUriSchemeAndHostWithoutCase() {
        var named = TestCertificates.signerWithAlternativeNames(ca, "tsa with uris",
                TestTimestampAuthority.uniformResourceIdentifier(TSA_URI),
                TestTimestampAuthority.uniformResourceIdentifier(TSA_URN));
        List<String> matching = List.of(TSA_URI, "HTTPS://TSA.EXAMPLE.ORG/rfc3161", "Https://Tsa.Example.Org/rfc3161",
                TSA_URN);
        List<String> mismatching = List.of(
                "https://tsa.example.org/RFC3161",
                "https://tsa.example.org:8443/rfc3161",
                "https://tsa.example.org:/rfc3161",
                "https://user@tsa.example.org/rfc3161",
                "https://tsa.example.org/rfc3161?query",
                "https://tsa.example.org/rfc3161#fragment",
                "http://tsa.example.org/rfc3161",
                OTHER_URI,
                "URN:example:tsa",
                "tsa.example.org/rfc3161",
                "https://tsa example.org/rfc3161");

        for (String uri : matching) {
            var result = verifyTsaTrusting(named.certificate(), named,
                    TestTimestampAuthority.uniformResourceIdentifier(uri));

            assertTrue(result.isOk(), () -> "the URI " + uri + ": " + result.detail());
        }
        for (String uri : mismatching) {
            var result = verifyTsaTrusting(named.certificate(), named,
                    TestTimestampAuthority.uniformResourceIdentifier(uri));

            assertEquals(TimeStampTokens.TSA_NAME_MISMATCH, result.detail(), () -> "the URI " + uri);
        }
    }

    @Test
    @DisplayName("GDR-TSA-2: the port of a URI matches only in its raw form, not as the number it denotes")
    void shouldCompareUriPortInRawForm() {
        var named = TestCertificates.signerWithAlternativeNames(ca, "tsa with port",
                TestTimestampAuthority.uniformResourceIdentifier(TSA_URI_WITH_PORT));
        List<String> matching = List.of(TSA_URI_WITH_PORT, "https://TSA.EXAMPLE.ORG:443/rfc3161");
        List<String> mismatching = List.of(
                "https://tsa.example.org:0443/rfc3161",
                TSA_URI,
                "https://tsa.example.org:8443/rfc3161");

        for (String uri : matching) {
            var result = verifyTsaTrusting(named.certificate(), named,
                    TestTimestampAuthority.uniformResourceIdentifier(uri));

            assertTrue(result.isOk(), () -> "the URI " + uri + ": " + result.detail());
        }
        for (String uri : mismatching) {
            var result = verifyTsaTrusting(named.certificate(), named,
                    TestTimestampAuthority.uniformResourceIdentifier(uri));

            assertEquals(TimeStampTokens.TSA_NAME_MISMATCH, result.detail(), () -> "the URI " + uri);
        }
    }

    private static List<String> logTexts() {
        List<String> texts = new ArrayList<>();
        for (LogRecord logRecord : List.copyOf(TestLoggerFactory.getTestHandler().getRecords())) {
            texts.add(String.valueOf(logRecord.getMessage()));
            if (logRecord.getParameters() != null) {
                for (Object parameter : logRecord.getParameters()) {
                    texts.add(String.valueOf(parameter));
                }
            }
        }
        return texts;
    }

    // ---------------------------------------------------------------- parameters of the algorithms

    /**
     * The {@code RSASSA-PSS-params} (RFC 4055, 3.1) of SHA-256, MGF1 with SHA-256 and a salt of 32 octets.
     */
    private static byte[] pssParameters() {
        return Der.sequence(
                Der.explicit(0, TestTimestampAuthority.algorithmIdentifier(TimeStampRequests.SHA_256)),
                Der.explicit(1, TestTimestampAuthority.algorithmIdentifier(ID_MGF1,
                        TestTimestampAuthority.algorithmIdentifier(TimeStampRequests.SHA_256))),
                Der.explicit(2, Der.integer(32)));
    }

    @Test
    @DisplayName("GDR-TSA-2: RSASSA-PSS, or a supported algorithm with other parameters, is ALGORITHM_UNSUPPORTED")
    void shouldRejectAlgorithmParameters() throws Exception {
        var subject = subject();
        byte[] tstInfo = tstInfo(subject);
        List<byte[]> middle = List.of(TestTimestampAuthority.certificatesField(rsaSigner));
        // the identifier is refused before the signature value is read, so the value is that of PKCS #1 v1.5
        byte[] pss = TestTimestampAuthority.builder(rsaSigner, tstInfo).middle(middle)
                .signatureAlgorithm(TestTimestampAuthority.algorithmIdentifier(ID_RSASSA_PSS, pssParameters()),
                        TestCertificates.RSA_SIGNATURE_ALGORITHM)
                .build();
        // a supported signature algorithm whose value verifies, only its parameters are not NULL
        byte[] signatureWithParameters = TestTimestampAuthority.builder(rsaSigner, tstInfo).middle(middle)
                .signatureAlgorithm(TestTimestampAuthority.algorithmIdentifier(TestCertificates.SHA256_WITH_RSA,
                        Der.integer(1)), TestCertificates.RSA_SIGNATURE_ALGORITHM)
                .build();
        byte[] digestWithParameters = TestTimestampAuthority.builder(rsaSigner, tstInfo).middle(middle)
                .digestAlgorithm(TestTimestampAuthority.algorithmIdentifier(TimeStampRequests.SHA_256,
                        Der.integer(1)))
                .build();
        var provider = provider(rsaCa.certificate());

        var pssResult = provider.verify(subject, pss, new byte[0]);
        var signatureResult = provider.verify(subject, signatureWithParameters, new byte[0]);
        var digestResult = provider.verify(subject, digestWithParameters, new byte[0]);

        assertAll(
                () -> assertEquals(StoreOutcome.SIGNATURE_INVALID, pssResult.outcome(), "outcome of RSASSA-PSS"),
                () -> assertEquals(TimeStampTokens.ALGORITHM_UNSUPPORTED, pssResult.detail(), "RSASSA-PSS"),
                () -> assertEquals(TimeStampTokens.ALGORITHM_UNSUPPORTED, signatureResult.detail(),
                        "sha256WithRSAEncryption with parameters"),
                () -> assertEquals(TimeStampTokens.ALGORITHM_UNSUPPORTED, digestResult.detail(),
                        "SHA-256 with parameters"));
    }

    @Test
    @DisplayName("GDR-TSA-2: absent or empty NULL parameters verify, a NULL with content or constructed is unreadable")
    void shouldReadNullAlgorithmParameters() throws Exception {
        var subject = subject();
        byte[] tstInfo = tstInfo(subject);
        List<byte[]> middle = List.of(TestTimestampAuthority.certificatesField(rsaSigner));
        // X.690, 8.8.2: a NULL has no content octets
        byte[] nullWithContent = Der.tlv(Der.NULL, new byte[]{0});
        // X.690, 8.8.1: the encoding of a null value is primitive
        byte[] constructedNull = Der.tlv(Der.CONSTRUCTED_NULL, new byte[0]);
        Map<String, byte[]> digestForms = Map.of(
                "absent", TestTimestampAuthority.algorithmIdentifier(TimeStampRequests.SHA_256),
                "an empty NULL", TestTimestampAuthority.algorithmIdentifier(TimeStampRequests.SHA_256,
                        Der.nullValue()),
                NULL_WITH_CONTENT, TestTimestampAuthority.algorithmIdentifier(TimeStampRequests.SHA_256,
                        nullWithContent),
                CONSTRUCTED_NULL, TestTimestampAuthority.algorithmIdentifier(TimeStampRequests.SHA_256,
                        constructedNull));
        Map<String, byte[]> signatureForms = Map.of(
                "absent", TestTimestampAuthority.algorithmIdentifier(TestCertificates.SHA256_WITH_RSA),
                "an empty NULL", TestTimestampAuthority.algorithmIdentifier(TestCertificates.SHA256_WITH_RSA,
                        Der.nullValue()),
                NULL_WITH_CONTENT, TestTimestampAuthority.algorithmIdentifier(TestCertificates.SHA256_WITH_RSA,
                        nullWithContent),
                CONSTRUCTED_NULL, TestTimestampAuthority.algorithmIdentifier(TestCertificates.SHA256_WITH_RSA,
                        constructedNull));
        var provider = provider(rsaCa.certificate());

        for (var form : digestForms.entrySet()) {
            byte[] token = TestTimestampAuthority.builder(rsaSigner, tstInfo).middle(middle)
                    .digestAlgorithm(form.getValue()).build();
            assertNullParameters("the digest algorithm with parameters " + form.getKey(), form.getKey(),
                    provider.verify(subject, token, new byte[0]));
        }
        for (var form : signatureForms.entrySet()) {
            byte[] token = TestTimestampAuthority.builder(rsaSigner, tstInfo).middle(middle)
                    .signatureAlgorithm(form.getValue(), TestCertificates.RSA_SIGNATURE_ALGORITHM).build();
            assertNullParameters("the signature algorithm with parameters " + form.getKey(), form.getKey(),
                    provider.verify(subject, token, new byte[0]));
        }
    }

    private static void assertNullParameters(String label, String form, StoreResult<Instant> result) {
        if (NULL_WITH_CONTENT.equals(form) || CONSTRUCTED_NULL.equals(form)) {
            assertAll(
                    () -> assertEquals(StoreOutcome.SIGNATURE_INVALID, result.outcome(), () -> "outcome of " + label),
                    () -> assertEquals(TimeStampTokens.UNREADABLE, result.detail(), () -> "detail of " + label));
        } else {
            assertTrue(result.isOk(), () -> label + ": " + result.detail());
        }
    }

    // ---------------------------------------------------------------- size of the proof

    @Test
    @DisplayName("GDR-TSA-2: a proof larger than the reply limit is refused before parsing, one at the limit is parsed")
    void shouldRefuseProofLargerThanLimit() throws Exception {
        var subject = subject();
        var provider = provider();

        var tooLarge = provider.verify(subject, new byte[TimestampTransport.MAX_REPLY_BYTES + 1], new byte[0]);

        assertRejected(StoreOutcome.SIGNATURE_INVALID, Rfc3161AnchorProvider.PROOF_TOO_LARGE, tooLarge);

        var atLimit = provider.verify(subject, new byte[TimestampTransport.MAX_REPLY_BYTES], new byte[0]);

        assertAll(
                () -> assertEquals(StoreOutcome.SIGNATURE_INVALID, atLimit.outcome(), "outcome at the limit"),
                () -> assertEquals(TimeStampTokens.UNREADABLE, atLimit.detail(), "the parser refuses the octets"));
    }
}
