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

import java.io.ByteArrayInputStream;
import java.io.Serial;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.InvalidAlgorithmParameterException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.Signature;
import java.security.cert.CertPathValidator;
import java.security.cert.CertPathValidatorException;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.CertificateParsingException;
import java.security.cert.PKIXParameters;
import java.security.cert.TrustAnchor;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javax.security.auth.x500.X500Principal;

import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;

/**
 * The verification of a DER {@code TimeStampToken} of <a href="https://www.rfc-editor.org/rfc/rfc3161">RFC 3161</a>
 * against the trusted certificates of {@code timestamp.trust}, on {@code java.security} alone.
 * <p>
 * A token is accepted only when every rule below holds; each names the section it follows:
 * <ol>
 * <li>The token is a CMS {@code ContentInfo} of {@code id-signedData} whose {@code SignedData} encapsulates content of
 * the type {@code id-ct-TSTInfo} (RFC 3161, 2.4.2; <a href="https://www.rfc-editor.org/rfc/rfc5652">RFC 5652</a>, 3 and
 * 5.1). Between the encapsulated content and the signer infos it carries at most one {@code certificates [0]} and then
 * at most one {@code crls [1]}, in that order (RFC 5652, 5.1); the CRLs are not used.</li>
 * <li>The {@code SignedData} carries exactly one {@code SignerInfo} (RFC 3161, 2.4.2: "there MUST be only one
 * signer").</li>
 * <li>The {@code SignerInfo} has signed attributes (RFC 5652, 5.3: required when the content type is not
 * {@code id-data}) with exactly one {@code contentType} attribute of the single value {@code id-ct-TSTInfo} (RFC 5652,
 * 11.1) and exactly one {@code messageDigest} attribute of the single value equal to the digest of the encapsulated
 * {@code TSTInfo} under the {@code digestAlgorithm} of the {@code SignerInfo} (RFC 5652, 5.4 and 11.2).</li>
 * <li>The signed attributes carry an ESS {@code signingCertificate} (RFC 2634, 5.4, its certificate hash SHA-1), a
 * {@code signingCertificateV2} (<a href="https://www.rfc-editor.org/rfc/rfc5035">RFC 5035</a>, 3, its hash algorithm
 * SHA-256 by default) or both, each at most once, as RFC 3161, 2.4.2 and
 * <a href="https://www.rfc-editor.org/rfc/rfc5816">RFC 5816</a>, 2.2.1 require; RFC 5035, 2 evaluates two present
 * attributes independently. The first certificate identifier of every present attribute names the signer certificate
 * by hash (RFC 2634, 5.4; RFC 5035, 3). The signer certificate is looked up among the certificates the token carries
 * and those of {@code timestamp.trust}: it must match every such hash and the {@code sid} of the {@code SignerInfo}
 * (RFC 5652, 5.3), whose issuer is compared as a distinguished name, not by its octets (RFC 5652, 10.2.4).</li>
 * <li>The signature verifies with {@link Signature} over the DER of the signed attributes under the explicit SET OF tag
 * (RFC 5652, 5.4), with ECDSA or RSA PKCS #1 v1.5 and SHA-256, SHA-384 or SHA-512
 * (<a href="https://www.rfc-editor.org/rfc/rfc5754">RFC 5754</a>, 2, 3.2 and 3.3), the parameters of the
 * {@code digestAlgorithm} and the {@code signatureAlgorithm} absent or NULL; any other algorithm is refused as
 * unsupported, so is one with other parameters, such as RSASSA-PSS with its {@code RSASSA-PSS-params}
 * (<a href="https://www.rfc-editor.org/rfc/rfc4056">RFC 4056</a>, 2).</li>
 * <li>The signer certificate carries the extended key usage extension, critical, with the single purpose
 * {@code id-kp-timeStamping} (RFC 3161, 2.3), and, when it carries the key usage extension, the bit
 * {@code digitalSignature} or {@code nonRepudiation} (RFC 5280, 4.2.1.3 and 4.2.1.12: both extensions are processed
 * independently, and these are the key usages consistent with {@code id-kp-timeStamping}).</li>
 * <li>The signer certificate is one of {@code timestamp.trust} and valid at the time the token states, or has a
 * certification path to a certificate of {@code timestamp.trust} at that time
 * (<a href="https://www.rfc-editor.org/rfc/rfc5280#section-6">RFC 5280, 6</a>): the module assembles the candidate
 * paths itself from the exact signer through the certificates the token carries, by issuer and subject name, so two
 * intermediates of one subject name are both tried, and {@link CertPathValidator} of the type PKIX validates each.
 * {@code CertPathBuilder} is not used, because its PKIX implementation in OpenJDK (checked in OpenJDK 25.0.3) retrieves
 * missing issuers over the Authority Information Access extension when the JVM enables it; no such retrieval takes
 * place. A signer of {@code timestamp.trust} that is self-issued (its subject is its issuer, RFC 5280, 6.1) is
 * validated the same way, as a path of itself alone anchored at itself, so the algorithm constraints of the JVM
 * ({@code jdk.certpath.disabledAlgorithms}) refuse a disabled key of it as they refuse one on a path (observed in
 * OpenJDK 25.0.3; no other JDK was checked). A signer of {@code timestamp.trust} issued by another certificate has no
 * path to itself and is only checked for its validity at the time the token states, so those constraints do not reach
 * its key: a recorded limit. A certificate of {@code timestamp.trust} ends a path only when its basic constraints
 * assert {@code cA} (RFC 5280, 4.2.1.9); any other, a version 1 certificate included, is trusted for the tokens it
 * signs itself and for nothing it issued. The validity of the certificate that ends a path is not checked (RFC 5280,
 * 6.1: the trust anchor is an input and no part of the path). Revocation checking is off: the module reaches no
 * network for a verification, and a revocation list carried in the token is not evaluated.</li>
 * <li>When the {@code TSTInfo} carries the optional {@code tsa}, it is one of the subject names of the signer
 * certificate (RFC 3161, 2.4.2: "MUST correspond to one of the subject names included in the certificate"): a
 * non-empty {@code directoryName} equal to the subject distinguished name by {@link X500Principal#equals}, every other
 * form equal by type and value to a subject alternative name, a {@code dNSName} without regard to case, the host-part
 * of an {@code rfc822Name} and the scheme and host of a {@code uniformResourceIdentifier} without regard to ASCII case
 * (RFC 5280, 7.2 and 7.5; RFC 3986, 6.2.2.1). Alternative names whose extension cannot be decoded, the
 * {@link CertificateParsingException} {@link X509Certificate#getSubjectAlternativeNames()} documents, name nothing, and
 * so do alternative names the platform decodes but cannot render, an {@code iPAddress} with a mask that is not
 * contiguous, found by reading the extension with {@link Der} first (see {@link #verify}). A token without {@code tsa}
 * is not restricted by it.</li>
 * </ol>
 * A token that cannot be read, or that breaks any rule, is {@link StoreOutcome#SIGNATURE_INVALID} with a fixed detail
 * that names the rule, never a value of the token. The imprint is not compared here: the provider compares it with the
 * subject.
 */
final class TimeStampTokens {

    /** The detail of a token that cannot be read. */
    static final String UNREADABLE = "rfc3161: the token cannot be read";

    /** The detail of a token with another number of signers than one. */
    static final String NOT_ONE_SIGNER = "rfc3161: the token does not have exactly one signer";

    /** The detail of signed attributes that do not match the content. */
    static final String ATTRIBUTES_MISMATCH = "rfc3161: the token's signed attributes do not match its content";

    /** The detail of a token whose signer certificate cannot be found. */
    static final String SIGNER_UNKNOWN = "rfc3161: the token's signer certificate is not known";

    /** The detail of an algorithm this verifier does not support. */
    static final String ALGORITHM_UNSUPPORTED = "rfc3161: the token uses an unsupported algorithm";

    /** The detail of a signature that does not verify. */
    static final String SIGNATURE_MISMATCH = "rfc3161: the token's signature does not verify";

    /** The detail of a signer certificate without the timestamping purpose. */
    static final String NOT_TIMESTAMPING = "rfc3161: the signer certificate is not a timestamping certificate";

    /** The detail of a signer certificate without a valid path to {@code timestamp.trust}. */
    static final String UNTRUSTED = "rfc3161: the signer certificate has no valid path to timestamp.trust";

    /** The detail of a token whose {@code tsa} is not a name of the signer certificate. */
    static final String TSA_NAME_MISMATCH = "rfc3161: the token's tsa is not a name of the signer certificate";

    /** The object identifier of the attribute {@code contentType} (RFC 5652, 11.1). */
    static final String CONTENT_TYPE = "1.2.840.113549.1.9.3";

    /** The object identifier of the attribute {@code messageDigest} (RFC 5652, 11.2). */
    static final String MESSAGE_DIGEST = "1.2.840.113549.1.9.4";

    /** The object identifier of the attribute {@code signingCertificate} (RFC 2634, 5.4). */
    static final String SIGNING_CERTIFICATE = "1.2.840.113549.1.9.16.2.12";

    /** The object identifier of the attribute {@code signingCertificateV2} (RFC 5035, 3). */
    static final String SIGNING_CERTIFICATE_V2 = "1.2.840.113549.1.9.16.2.47";

    /** The object identifier of {@code id-kp-timeStamping} (RFC 5280, 4.2.1.12). */
    static final String ID_KP_TIME_STAMPING = "1.3.6.1.5.5.7.3.8";

    /** The object identifier of the extended key usage extension (RFC 5280, 4.2.1.12). */
    static final String EXTENDED_KEY_USAGE = "2.5.29.37";

    /** The object identifier of the subject key identifier extension (RFC 5280, 4.2.1.2). */
    static final String SUBJECT_KEY_IDENTIFIER = "2.5.29.14";

    /** The object identifier of {@code rsaEncryption} (RFC 5754, 3.2). */
    static final String RSA_ENCRYPTION = "1.2.840.113549.1.1.1";

    /** The JCA name of SHA-1, the certificate hash of {@code signingCertificate} only (RFC 2634, 5.4). */
    private static final String SHA_1 = "SHA-1";

    /** The JCA name of SHA-256 (the object identifier is {@link TimeStampRequests#SHA_256}). */
    private static final String SHA_256 = "SHA-256";

    /** The JCA name of SHA-384. */
    private static final String SHA_384 = "SHA-384";

    /** The JCA name of SHA-512. */
    private static final String SHA_512 = "SHA-512";

    /** The digest algorithms by object identifier (RFC 5754, 2). */
    private static final Map<String, String> DIGESTS = Map.of(
            TimeStampRequests.SHA_256, SHA_256,
            "2.16.840.1.101.3.4.2.2", SHA_384,
            "2.16.840.1.101.3.4.2.3", SHA_512);

    /** The signature algorithms by object identifier: the digest they imply and the JCA name (RFC 5754, 3.2, 3.3). */
    private static final Map<String, List<String>> SIGNATURES = Map.of(
            "1.2.840.10045.4.3.2", List.of(SHA_256, "SHA256withECDSA"),
            "1.2.840.10045.4.3.3", List.of(SHA_384, "SHA384withECDSA"),
            "1.2.840.10045.4.3.4", List.of(SHA_512, "SHA512withECDSA"),
            "1.2.840.113549.1.1.11", List.of(SHA_256, "SHA256withRSA"),
            "1.2.840.113549.1.1.12", List.of(SHA_384, "SHA384withRSA"),
            "1.2.840.113549.1.1.13", List.of(SHA_512, "SHA512withRSA"));

    /** The JCA names of RSA PKCS #1 v1.5 by digest, for {@code rsaEncryption} as signature algorithm (RFC 5754, 3.2). */
    private static final Map<String, String> RSA_BY_DIGEST = Map.of(
            SHA_256, "SHA256withRSA",
            SHA_384, "SHA384withRSA",
            SHA_512, "SHA512withRSA");

    /** The bit {@code digitalSignature} of the key usage extension (RFC 5280, 4.2.1.3). */
    private static final int DIGITAL_SIGNATURE = 0;

    /** The bit {@code nonRepudiation}, now {@code contentCommitment}, of the key usage extension (RFC 5280, 4.2.1.3). */
    private static final int NON_REPUDIATION = 1;

    /** The tag number of {@code rfc822Name} of a {@code GeneralName} (RFC 5280, 4.2.1.6). */
    private static final int RFC822_NAME = 1;

    /** The tag number of {@code dNSName}. */
    private static final int DNS_NAME = 2;

    /** The tag number of {@code directoryName}. */
    private static final int DIRECTORY_NAME = 4;

    /** The tag number of {@code uniformResourceIdentifier}. */
    private static final int URI = 6;

    /** The tag number of {@code iPAddress}. */
    private static final int IP_ADDRESS = 7;

    /** The tag number of {@code registeredID}, the last form of a {@code GeneralName}. */
    private static final int REGISTERED_ID = 8;

    /** The object identifier of the subject alternative name extension (RFC 5280, 4.2.1.6). */
    private static final String SUBJECT_ALT_NAME = "2.5.29.17";

    /** The octets of an IPv6 address; an {@code iPAddress} of twice as many carries a mask after the address. */
    private static final int IPV6_OCTETS = 16;

    private TimeStampTokens() {
        // static helpers only
    }

    /**
     * Verifies a token against trusted certificates.
     * <p>
     * The checks catch the exceptions the JDK documents for them by type and return the broken rule. An unchecked
     * exception of the platform that the JDK does not document is not caught and propagates unchanged. The one known,
     * the {@code RuntimeException} "IPAddress cannot be parsed" OpenJDK 25 throws from
     * {@link X509Certificate#getSubjectAlternativeNames()} for a signer certificate whose iPAddress of 32 octets has a
     * mask that is not contiguous, is not reached: the alternative names are read with {@link Der} first, and such a
     * certificate names nothing, so a token whose {@code tsa} is not a {@code directoryName} is
     * {@link StoreOutcome#SIGNATURE_INVALID} with the detail {@value #TSA_NAME_MISMATCH}.
     *
     * @param token the DER encoding of the {@code TimeStampToken}
     * @param trust the certificates of {@code timestamp.trust}, never empty
     * @return {@link StoreOutcome#OK} with the {@code TSTInfo}, whose time and imprint the caller reads, or
     *         {@link StoreOutcome#SIGNATURE_INVALID} with the detail of the broken rule
     * @throws NullPointerException if an argument is {@code null}
     */
    static StoreResult<TimeStampRequests.TstInfo> verify(byte[] token, List<X509Certificate> trust) {
        Objects.requireNonNull(token, "token");
        Objects.requireNonNull(trust, "trust");
        try {
            return StoreResult.ok(check(token, trust));
        } catch (Der.DerException _) {
            return StoreResult.of(StoreOutcome.SIGNATURE_INVALID, UNREADABLE);
        } catch (Rejected e) {
            return StoreResult.of(StoreOutcome.SIGNATURE_INVALID, e.detail());
        }
    }

    private static TimeStampRequests.TstInfo check(byte[] token, List<X509Certificate> trust)
            throws Der.DerException, Rejected {
        // RFC 5652, 5.1: the signed data holds, in this order, its version, the digest algorithms, the encapsulated
        // content, the optional certificates under the implicit tag 0, the optional CRLs under the implicit tag 1 and
        // the signer infos
        List<Der.Element> signedData = TimeStampRequests.signedData(token);
        signedData.getFirst().integer();
        signedData.get(1).children(Der.SET);
        // RFC 5652, 5.2 and RFC 3161, 2.4.2: the encapsulated content is a TSTInfo
        byte[] content = TimeStampRequests.tstContent(signedData);
        TimeStampRequests.TstInfo info = TimeStampRequests.TstInfo.parse(content);
        List<X509Certificate> carried = carriedCertificates(signedData.subList(3, signedData.size() - 1));
        // RFC 3161, 2.4.2: there MUST be only one signer
        List<Der.Element> signerInfos = signedData.getLast().children(Der.SET);
        if (signerInfos.size() != 1) {
            throw new Rejected(NOT_ONE_SIGNER);
        }
        var signer = SignerInfo.parse(signerInfos.getFirst());
        String digest = algorithmName(DIGESTS, plain(signer.digestAlgorithm()));
        List<EssCertId> identifiers = checkAttributes(signer, content, digest);
        X509Certificate certificate = signerCertificate(signer, identifiers, carried, trust);
        checkSignature(signer, certificate, digest);
        checkTsaName(info.tsa(), certificate);
        checkTimeStamping(certificate);
        checkPath(certificate, carried, trust, info.genTime());
        return info;
    }

    /**
     * Reads the optional fields between the encapsulated content and the signer infos (RFC 5652, 5.1): the
     * certificates under the implicit tag 0, then the CRLs under the implicit tag 1, each at most once and in that
     * order. The CRLs are not used.
     *
     * @param fields the fields between the encapsulated content and the signer infos
     * @return the certificates the token carries, possibly none
     * @throws Der.DerException if a field is unknown, duplicate or out of order
     */
    private static List<X509Certificate> carriedCertificates(List<Der.Element> fields) throws Der.DerException {
        int index = 0;
        List<X509Certificate> carried = new ArrayList<>();
        if (index < fields.size() && fields.get(index).tag() == Der.contextConstructed(0)) {
            carried.addAll(certificates(fields.get(index)));
            index++;
        }
        if (index < fields.size() && fields.get(index).tag() == Der.contextConstructed(1)) {
            fields.get(index).children();
            index++;
        }
        if (index != fields.size()) {
            throw new Der.DerException("signed data with an unknown, duplicate or misplaced field");
        }
        return carried;
    }

    // ---------------------------------------------------------------- certificates of the token

    private static List<X509Certificate> certificates(Der.Element field) throws Der.DerException {
        // RFC 5652, 10.2.3: CertificateChoices; only the plain Certificate, a SEQUENCE, is read, the obsolete and
        // other forms carry no certificate this verifier uses
        CertificateFactory factory = x509Factory();
        List<X509Certificate> certificates = new ArrayList<>();
        for (Der.Element choice : field.children()) {
            if (choice.tag() != Der.TAG_SEQUENCE) {
                continue;
            }
            try {
                if (factory.generateCertificate(new ByteArrayInputStream(choice.encoded()))
                        instanceof X509Certificate x509) {
                    certificates.add(x509);
                }
            } catch (CertificateException _) {
                throw new Der.DerException("certificate unreadable");
            }
        }
        return certificates;
    }

    /**
     * Returns a factory of X.509 certificates.
     *
     * @return the factory
     */
    static CertificateFactory x509Factory() {
        try {
            return CertificateFactory.getInstance("X.509");
        } catch (CertificateException e) {
            // every Java SE implementation must support the X.509 certificate type (CertificateFactory, "Java Security
            // Standard Algorithm Names"), so this is a broken platform, not an outcome
            throw new IllegalStateException("X.509 certificates are not available", e);
        }
    }

    // ---------------------------------------------------------------- signed attributes

    private static List<EssCertId> checkAttributes(SignerInfo signer, byte[] content, String digest)
            throws Der.DerException, Rejected {
        byte[] contentType = null;
        byte[] messageDigest = null;
        Der.Element signingCertificate = null;
        Der.Element signingCertificateV2 = null;
        // RFC 5652, 5.3: an attribute is a sequence of its type and the set of its values
        for (Der.Element attribute : signer.signedAttributes().children()) {
            List<Der.Element> parts = attribute.children(Der.TAG_SEQUENCE);
            if (parts.size() != 2) {
                throw new Der.DerException("attribute malformed");
            }
            String type = parts.getFirst().oid();
            List<Der.Element> values = parts.get(1).children(Der.SET);
            switch (type) {
                case CONTENT_TYPE -> contentType = single(contentType, values).encoded();
                case MESSAGE_DIGEST -> messageDigest = single(messageDigest, values).octets();
                case SIGNING_CERTIFICATE -> signingCertificate = single(signingCertificate, values);
                case SIGNING_CERTIFICATE_V2 -> signingCertificateV2 = single(signingCertificateV2, values);
                default -> {
                    // other signed attributes are covered by the signature and not interpreted
                }
            }
        }
        // RFC 5652, 11.1: the content type attribute names the type of the encapsulated content
        if (contentType == null
                || !Arrays.equals(contentType, Der.oid(TimeStampRequests.ID_CT_TST_INFO))) {
            throw new Rejected(ATTRIBUTES_MISMATCH);
        }
        // RFC 5652, 11.2 and 5.4: the message digest is the digest of the content octets of eContent
        if (messageDigest == null || !MessageDigest.isEqual(messageDigest, TimeStampRequests.digest(digest, content))) {
            throw new Rejected(ATTRIBUTES_MISMATCH);
        }
        // RFC 3161, 2.4.2 and RFC 5816, 2.2.1: a signing certificate attribute must be present; RFC 5035, 2: when
        // both are present, they are evaluated independently
        List<EssCertId> identifiers = new ArrayList<>(2);
        if (signingCertificate != null) {
            identifiers.add(EssCertId.parse(signingCertificate, false));
        }
        if (signingCertificateV2 != null) {
            identifiers.add(EssCertId.parse(signingCertificateV2, true));
        }
        if (identifiers.isEmpty()) {
            throw new Rejected(SIGNER_UNKNOWN);
        }
        return identifiers;
    }

    private static Der.Element single(@Nullable Object previous, List<Der.Element> values) throws Rejected {
        // RFC 5652, 11.1 and 11.2: each attribute MUST occur once and have a single value; RFC 3161, 2.4.2 asks the
        // same of the signing certificate attribute
        if (previous != null || values.size() != 1) {
            throw new Rejected(ATTRIBUTES_MISMATCH);
        }
        return values.getFirst();
    }

    // ---------------------------------------------------------------- signer certificate

    private static X509Certificate signerCertificate(SignerInfo signer, List<EssCertId> identifiers,
            List<X509Certificate> carried, List<X509Certificate> trust) throws Rejected {
        List<X509Certificate> candidates = new ArrayList<>(carried);
        candidates.addAll(trust);
        for (X509Certificate candidate : candidates) {
            if (signer.identifies(candidate) && namedByAll(identifiers, candidate)) {
                return candidate;
            }
        }
        throw new Rejected(SIGNER_UNKNOWN);
    }

    /**
     * Tells whether every signing certificate attribute names a certificate: the first identifier of each holds the
     * hash of the certificate (RFC 2634, 5.4; RFC 5035, 3 and 5.4).
     */
    private static boolean namedByAll(List<EssCertId> identifiers, X509Certificate candidate) {
        byte[] encoded;
        try {
            encoded = candidate.getEncoded();
        } catch (CertificateException _) {
            return false;
        }
        for (EssCertId identifier : identifiers) {
            if (!MessageDigest.isEqual(identifier.hash(), TimeStampRequests.digest(identifier.algorithm(), encoded))) {
                return false;
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- signature

    private static void checkSignature(SignerInfo signer, X509Certificate certificate, String digest)
            throws Rejected {
        String algorithm = signatureName(signer.signatureAlgorithm(), digest);
        // RFC 5652, 5.4: the signature covers the DER of the signed attributes with the explicit SET OF tag in place of
        // the implicit [0] of the SignerInfo
        byte[] signed = signer.signedAttributes().encoded();
        signed[0] = (byte) Der.SET;
        try {
            Signature verifier = Signature.getInstance(algorithm);
            verifier.initVerify(certificate.getPublicKey());
            verifier.update(signed);
            if (!verifier.verify(signer.signature())) {
                throw new Rejected(SIGNATURE_MISMATCH);
            }
        } catch (NoSuchAlgorithmException _) {
            throw new Rejected(ALGORITHM_UNSUPPORTED);
        } catch (GeneralSecurityException _) {
            // a key that does not fit the algorithm, or a signature value that is no valid encoding
            throw new Rejected(SIGNATURE_MISMATCH);
        }
    }

    private static String signatureName(TimeStampRequests.Algorithm algorithm, String digest) throws Rejected {
        String oid = plain(algorithm);
        // RFC 5754, 3.2: rsaEncryption names RSA PKCS #1 v1.5 with the digest of the SignerInfo
        if (RSA_ENCRYPTION.equals(oid)) {
            return algorithmName(RSA_BY_DIGEST, digest);
        }
        List<String> named = SIGNATURES.get(oid);
        // RFC 5754, 3.2 and 3.3: the hash of the signature algorithm is the digest algorithm of the SignerInfo
        if (named == null || !named.getFirst().equals(digest)) {
            throw new Rejected(ALGORITHM_UNSUPPORTED);
        }
        return named.get(1);
    }

    /**
     * Returns the object identifier of an algorithm whose parameters are absent or an empty NULL, the only form of the
     * supported algorithms (RFC 5754, 2, 3.2 and 3.3); an algorithm with other parameters, such as RSASSA-PSS with its
     * {@code RSASSA-PSS-params} (<a href="https://www.rfc-editor.org/rfc/rfc4056">RFC 4056</a>, 2), is not
     * supported.
     */
    private static String plain(TimeStampRequests.Algorithm algorithm) throws Rejected {
        if (!algorithm.plainParameters()) {
            throw new Rejected(ALGORITHM_UNSUPPORTED);
        }
        return algorithm.oid();
    }

    // ---------------------------------------------------------------- name of the authority

    /**
     * Checks the optional {@code tsa} of the {@code TSTInfo}: when present, it names the authority and must be one of
     * the subject names of the signer certificate (RFC 3161, 2.4.2). A non-empty {@code directoryName} is compared with
     * the subject distinguished name by {@link X500Principal#equals}; every other form with the subject alternative
     * names of the certificate, by type and value (see {@link TokenName}).
     */
    private static void checkTsaName(Der.@Nullable Element tsa, X509Certificate certificate) throws Rejected {
        if (tsa != null && !namesSigner(tsa, certificate)) {
            throw new Rejected(TSA_NAME_MISMATCH);
        }
    }

    private static boolean namesSigner(Der.Element name, X509Certificate certificate) {
        if (name.tag() == Der.contextConstructed(DIRECTORY_NAME)) {
            return namesSubject(name, certificate);
        }
        // the name of the token is read once, for its tag, and compared with every alternative name
        TokenName expected = TokenName.of(name);
        if (expected == null) {
            return false;
        }
        if (!renderableAlternativeNames(certificate)) {
            return false;
        }
        Collection<List<?>> alternatives;
        try {
            alternatives = certificate.getSubjectAlternativeNames();
        } catch (CertificateParsingException _) {
            // the one exception X509Certificate.getSubjectAlternativeNames() documents: an extension that cannot be
            // decoded names nothing; an unchecked exception of the provider propagates (see verify)
            return false;
        }
        if (alternatives == null) {
            return false;
        }
        for (List<?> alternative : alternatives) {
            if (alternative.size() >= 2 && alternative.getFirst() instanceof Integer type
                    && expected.matches(type, alternative.get(1))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the platform can render every subject alternative name of the certificate, read with {@link Der} before
     * {@link X509Certificate#getSubjectAlternativeNames()} is called. OpenJDK 25.0.3 {@code X509CertImpl.makeAltNames}
     * renders an {@code iPAddress} through {@code IPAddressName.getName()}, which throws an {@code IOException} for an
     * address of 32 octets, an IPv6 address with a mask, whose mask bits are not contiguous ones followed by zeros, and
     * wraps it in a raw {@link RuntimeException} ("IPAddress cannot be parsed"; checked against
     * {@code sun/security/x509/X509CertImpl.java} and {@code IPAddressName.java} of
     * OpenJDK 25.0.3). Such a name, like an extension that cannot be read, names nothing, so the token's {@code tsa} does
     * not name the signer and the proof is {@link StoreOutcome#SIGNATURE_INVALID}, with no unchecked exception to catch.
     * Every other length of an {@code iPAddress} is rendered or refused as a {@link CertificateParsingException} by the
     * platform itself.
     *
     * @return {@code false} for an extension {@link Der} cannot read or an {@code iPAddress} whose mask is not
     *         contiguous; {@code true} otherwise, also without the extension
     */
    private static boolean renderableAlternativeNames(X509Certificate certificate) {
        byte[] extension = certificate.getExtensionValue(SUBJECT_ALT_NAME);
        if (extension == null) {
            return true;
        }
        try {
            // the extension value is the DER encoding of the OCTET STRING extnValue, which holds GeneralNames
            byte[] names = Der.parse(extension).expect(Der.OCTET_STRING).content();
            for (Der.Element name : Der.parse(names).children(Der.TAG_SEQUENCE)) {
                if (name.tag() == Der.contextPrimitive(IP_ADDRESS) && !contiguousMask(name.content())) {
                    return false;
                }
            }
            return true;
        } catch (Der.DerException _) {
            return false;
        }
    }

    /**
     * Whether the mask of an IPv6 {@code iPAddress} with a mask (32 octets) is a run of ones followed by zeros only,
     * the check of OpenJDK 25.0.3 {@code IPAddressName.getName()}; an address of another length has no such check.
     */
    private static boolean contiguousMask(byte[] address) {
        if (address.length != 2 * IPV6_OCTETS) {
            return true;
        }
        boolean zeroSeen = false;
        for (int index = IPV6_OCTETS; index < address.length; index++) {
            for (int bit = Byte.SIZE - 1; bit >= 0; bit--) {
                boolean one = (address[index] >> bit & 1) == 1;
                if (!one) {
                    zeroSeen = true;
                } else if (zeroSeen) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Compares a {@code directoryName} with the subject of the certificate by {@link X500Principal#equals}. An empty
     * {@code Name} names nothing: it would equal the empty subject of a certificate whose names are all in its subject
     * alternative names (RFC 5280, 4.1.2.6), none of which it names.
     */
    private static boolean namesSubject(Der.Element name, X509Certificate certificate) {
        // directoryName [4] Name: the tag is explicit, because Name is a CHOICE (X.680, 31.2.7)
        try {
            Der.Element inner = name.inner();
            if (inner.children(Der.TAG_SEQUENCE).isEmpty()) {
                return false;
            }
            return new X500Principal(inner.encoded()).equals(certificate.getSubjectX500Principal());
        } catch (Der.DerException | IllegalArgumentException _) {
            return false;
        }
    }

    /**
     * A {@code GeneralName} of the token other than a {@code directoryName}, read once for its tag and compared with
     * the subject alternative names in the form {@link X509Certificate#getSubjectAlternativeNames()} returns them:
     * {@code rfc822Name}, {@code dNSName} and {@code uniformResourceIdentifier} as the string, {@code iPAddress} in the
     * notation of {@link InetAddress#getHostAddress()}, {@code registeredID} as the dotted object identifier, and
     * {@code otherName}, {@code x400Address} and {@code ediPartyName} as a DER encoding whose content is compared, its
     * universal tag in place of the context-specific one (OpenJDK, {@code X509CertImpl.makeAltNames}, checked in
     * OpenJDK 25.0.3).
     * <p>
     * A {@code dNSName} is compared without regard to case (RFC 5280, 7.2: "a case-insensitive exact match on the
     * entire DNS name"). An {@code rfc822Name} matches when its local-part is an exact match and its host-part, after
     * the last {@code @}, matches without regard to ASCII case (RFC 5280, 7.5); a value without {@code @} is compared
     * exactly. A {@code uniformResourceIdentifier} matches when its scheme and host match without regard to ASCII case
     * and every other component exactly (<a href="https://www.rfc-editor.org/rfc/rfc3986#section-6.2.2.1">RFC 3986,
     * 6.2.2.1</a>: "the scheme and host are case-insensitive"; RFC 5280, 7.4 normalizes both to lowercase before a
     * case-sensitive exact match); a value that is no absolute URI with a host is compared exactly. No further
     * normalization is applied.
     */
    private static final class TokenName {

        /** The tag number of the form. */
        private final int type;

        /** The value of a primitive form, or {@code null} for a constructed one. */
        private final @Nullable String text;

        /** The content of a constructed form, or {@code null} for a primitive one. */
        private final byte @Nullable [] constructed;

        private TokenName(int type, @Nullable String text, byte @Nullable [] constructed) {
            this.type = type;
            this.text = text;
            this.constructed = constructed;
        }

        /**
         * Reads a {@code GeneralName} of the token.
         *
         * @param name the element under its own tag
         * @return the name, or {@code null} when it is of no form compared here or its value cannot be read
         */
        static @Nullable TokenName of(Der.Element name) {
            for (int type = 0; type <= REGISTERED_ID; type++) {
                if (name.tag() == Der.contextPrimitive(type)) {
                    String text = primitive(type, name.content());
                    return text == null ? null : new TokenName(type, text, null);
                }
                if (name.tag() == Der.contextConstructed(type) && type != DIRECTORY_NAME) {
                    return new TokenName(type, null, name.content());
                }
            }
            return null;
        }

        private static @Nullable String primitive(int type, byte[] content) {
            return switch (type) {
                case RFC822_NAME, DNS_NAME, URI -> ascii(content);
                case IP_ADDRESS -> ipAddress(content);
                case REGISTERED_ID -> registeredId(content);
                default -> null;
            };
        }

        /**
         * Compares this name with one subject alternative name.
         *
         * @param alternativeType the type of the alternative name
         * @param value           its value
         * @return whether both are of the same form and equal
         */
        boolean matches(int alternativeType, Object value) {
            if (alternativeType != type) {
                return false;
            }
            if (constructed != null) {
                return value instanceof byte[] encoded && Arrays.equals(constructed, content(encoded));
            }
            if (!(value instanceof String other)) {
                return false;
            }
            String own = Objects.requireNonNull(text, "text");
            return switch (type) {
                case RFC822_NAME -> sameMailbox(own, other);
                case DNS_NAME -> own.equalsIgnoreCase(other);
                case URI -> sameUri(own, other);
                default -> own.equals(other);
            };
        }

        /**
         * Compares two {@code rfc822Name}s: the local-part exactly, the host-part after the last {@code @} without regard
         * to ASCII case (RFC 5280, 7.5); two values without {@code @} exactly.
         */
        private static boolean sameMailbox(String first, String second) {
            int firstAt = first.lastIndexOf('@');
            int secondAt = second.lastIndexOf('@');
            if (firstAt < 0 || secondAt < 0) {
                return first.equals(second);
            }
            return first.substring(0, firstAt).equals(second.substring(0, secondAt))
                    && asciiEqualsIgnoreCase(first.substring(firstAt + 1), second.substring(secondAt + 1));
        }

        /**
         * Compares two {@code uniformResourceIdentifier}s: the scheme and the host without regard to ASCII case, the user
         * information, the port, the path, the query and the fragment exactly, each in its raw, percent-encoded form (RFC
         * 3986, 6.2.2.1). The port is compared through the raw authority without regard to ASCII case: with the user
         * information equal and the host equal without case, the rest of the authority is the port with its delimiter,
         * whose digits carry no case, so {@code :443} differs from {@code :0443} and from no port. Two values of which
         * one is no absolute URI with a host are compared exactly.
         */
        private static boolean sameUri(String first, String second) {
            if (first.equals(second)) {
                return true;
            }
            URI one;
            URI two;
            try {
                one = new URI(first);
                two = new URI(second);
            } catch (URISyntaxException _) {
                return false;
            }
            if (one.getScheme() == null || two.getScheme() == null || one.getHost() == null
                    || two.getHost() == null) {
                return false;
            }
            return asciiEqualsIgnoreCase(one.getScheme(), two.getScheme())
                    && asciiEqualsIgnoreCase(one.getHost(), two.getHost())
                    && Objects.equals(one.getRawUserInfo(), two.getRawUserInfo())
                    && asciiEqualsIgnoreCase(one.getRawAuthority(), two.getRawAuthority())
                    && Objects.equals(one.getRawPath(), two.getRawPath())
                    && Objects.equals(one.getRawQuery(), two.getRawQuery())
                    && Objects.equals(one.getRawFragment(), two.getRawFragment());
        }

        /** Compares two texts, folding only the ASCII letters A to Z onto a to z. */
        private static boolean asciiEqualsIgnoreCase(String first, String second) {
            if (first.length() != second.length()) {
                return false;
            }
            for (int index = 0; index < first.length(); index++) {
                if (asciiLower(first.charAt(index)) != asciiLower(second.charAt(index))) {
                    return false;
                }
            }
            return true;
        }

        private static char asciiLower(char character) {
            return character >= 'A' && character <= 'Z' ? (char) (character + ('a' - 'A')) : character;
        }

        /** Reads an IA5String, ASCII only (X.680, 41); {@code null} for an octet outside it. */
        private static @Nullable String ascii(byte[] content) {
            for (byte octet : content) {
                if ((octet & 0xFF) > 0x7F) {
                    return null;
                }
            }
            return new String(content, StandardCharsets.US_ASCII);
        }

        /** Renders the four or sixteen octets of an {@code iPAddress} (RFC 5280, 4.2.1.6); {@code null} otherwise. */
        private static @Nullable String ipAddress(byte[] content) {
            if (content.length != 4 && content.length != 16) {
                return null;
            }
            try {
                // an address of octets is never looked up
                return InetAddress.getByAddress(content).getHostAddress();
            } catch (UnknownHostException _) {
                return null;
            }
        }

        /** Reads the content of a {@code registeredID} as an object identifier; {@code null} if it is none. */
        private static @Nullable String registeredId(byte[] content) {
            try {
                return Der.parse(Der.tlv(Der.TAG_OID, content)).oid();
            } catch (Der.DerException _) {
                return null;
            }
        }

        /** Reads the content of a DER encoding; {@code null} if it is none. */
        private static byte @Nullable [] content(byte[] encoded) {
            try {
                return Der.parse(encoded.clone()).content();
            } catch (Der.DerException _) {
                return null;
            }
        }
    }

    // ---------------------------------------------------------------- purpose and path

    private static void checkTimeStamping(X509Certificate certificate) throws Rejected {
        // RFC 3161, 2.3: the certificate MUST contain only one instance of the extended key usage extension, with the
        // single purpose id-kp-timeStamping, and the extension MUST be critical
        Set<String> critical = certificate.getCriticalExtensionOIDs();
        List<String> purposes;
        try {
            purposes = certificate.getExtendedKeyUsage();
        } catch (CertificateParsingException _) {
            throw new Rejected(NOT_TIMESTAMPING);
        }
        if (critical == null || !critical.contains(EXTENDED_KEY_USAGE)
                || purposes == null || !List.of(ID_KP_TIME_STAMPING).equals(purposes)) {
            throw new Rejected(NOT_TIMESTAMPING);
        }
        // RFC 5280, 4.2.1.12: key usage and extended key usage are processed independently and the certificate is used
        // only for a purpose consistent with both; for id-kp-timeStamping that is digitalSignature and/or
        // nonRepudiation (4.2.1.3). A certificate without the key usage extension is not restricted by it.
        boolean[] usage = certificate.getKeyUsage();
        if (usage != null && !bit(usage, DIGITAL_SIGNATURE) && !bit(usage, NON_REPUDIATION)) {
            throw new Rejected(NOT_TIMESTAMPING);
        }
    }

    private static boolean bit(boolean[] bits, int index) {
        return index < bits.length && bits[index];
    }

    private static void checkPath(X509Certificate signer, List<X509Certificate> carried, List<X509Certificate> trust,
            Instant at) throws Rejected {
        // the owner's decision HO-21: X509Certificate.checkValidity(Date) and PKIXParameters.setDate(Date) take a
        // java.util.Date and have no java.time overload, so the Date is held here and passed on unchanged
        @SuppressWarnings("java:S2143") Date date = Date.from(at);
        if (trust.contains(signer)) {
            if (selfIssued(signer)) {
                // RFC 5280, 6.1: a self-issued certificate is validated as a path of itself, anchored at itself, so
                // the algorithm constraints of the PKIX validator reach its key as they reach the key of a path
                List<X509Certificate> alone = List.of(signer);
                if (!new PathSearch(List.of(), alone, parameters(alone, date)).search(signer)) {
                    throw new Rejected(UNTRUSTED);
                }
                return;
            }
            // a directly trusted certificate issued by another has no path to itself; only its validity is checked
            try {
                signer.checkValidity(date);
                return;
            } catch (CertificateException _) {
                throw new Rejected(UNTRUSTED);
            }
        }
        // RFC 5280, 4.2.1.9 and 6.1.4 (k): only a certificate of a CA issues another. The PKIX validator checks that of
        // the certificates of a path and not of its anchor, so a trusted certificate that is no CA is no anchor
        List<X509Certificate> authorities = trust.stream().filter(TimeStampTokens::isAuthority).toList();
        if (authorities.isEmpty()
                || !new PathSearch(carried, authorities, parameters(authorities, date)).search(signer)) {
            throw new Rejected(UNTRUSTED);
        }
    }

    /** Tells whether a certificate is one of a CA: its basic constraints assert {@code cA} (RFC 5280, 4.2.1.9). */
    private static boolean isAuthority(X509Certificate certificate) {
        return certificate.getBasicConstraints() >= 0;
    }

    /** Tells whether a certificate is self-issued: its subject is its issuer (RFC 5280, 6.1). */
    private static boolean selfIssued(X509Certificate certificate) {
        return certificate.getSubjectX500Principal().equals(certificate.getIssuerX500Principal());
    }

    /**
     * Builds the parameters of a PKIX validation: the anchors, the date of the token and no revocation checking.
     *
     * @param anchors the trusted certificates, never empty
     * @param date    the time the token states
     * @return the parameters
     * @throws Rejected if the anchors are refused, which an empty set alone is
     */
    private static PKIXParameters parameters(List<X509Certificate> anchors,
            // the owner's decision HO-21: PKIXParameters.setDate(Date), like
            // X509Certificate.checkValidity(Date), takes a java.util.Date and has no java.time overload
            @SuppressWarnings("java:S2143") Date date) throws Rejected {
        Set<TrustAnchor> trustAnchors = new HashSet<>();
        for (X509Certificate certificate : anchors) {
            trustAnchors.add(new TrustAnchor(certificate, null));
        }
        PKIXParameters parameters;
        try {
            parameters = new PKIXParameters(trustAnchors);
        } catch (InvalidAlgorithmParameterException _) {
            // only an empty set of anchors is refused, and no caller passes one
            throw new Rejected(UNTRUSTED);
        }
        // no network is reached for a verification; a revocation list the token carries is not evaluated
        parameters.setRevocationEnabled(false);
        parameters.setDate(date);
        return parameters;
    }

    /**
     * The search of a certification path from the signer to {@code timestamp.trust}, assembled in process from the
     * certificates the token carries. {@code CertPathBuilder} is not used: the PKIX builder of OpenJDK fetches a
     * missing issuer from the {@code caIssuers} URI of the Authority Information Access extension when the JVM runs
     * with {@code com.sun.security.enableAIAcaIssuers=true}, a flag {@code sun.security.provider.certpath.Builder}
     * reads once into a static final field (checked in OpenJDK 25.0.3), so it cannot be switched off for one call; newer
     * updates fetch only from a URI {@code com.sun.security.allowedAIALocations} admits (observed in OpenJDK 25.0.3),
     * which an application may set as well. {@link CertPathValidator} validates each candidate and fetches nothing.
     * <p>
     * The search runs depth-first from the signer: each step follows a carried certificate whose subject is the issuer
     * of the last certificate, every such certificate is tried, a certificate already on the path is not added again,
     * and a path holds at most {@value #MAX_PATH_LENGTH} certificates. A path whose last certificate is issued under
     * the name of a trusted CA is validated, and the first that validates is accepted. At most
     * {@value #MAX_CANDIDATES} paths are examined, so a token cannot make the search unbounded.
     */
    private static final class PathSearch {

        /** The largest number of certificates of a path, the anchor not counted. */
        static final int MAX_PATH_LENGTH = 16;

        /** The largest number of paths examined for one token. */
        static final int MAX_CANDIDATES = 256;

        private final List<X509Certificate> carried;
        private final Set<X500Principal> anchorNames = new HashSet<>();
        private final PKIXParameters parameters;
        private final CertPathValidator validator;
        private final CertificateFactory factory = x509Factory();
        private final List<X509Certificate> path = new ArrayList<>();
        private int examined;

        PathSearch(List<X509Certificate> carried, List<X509Certificate> trust, PKIXParameters parameters) {
            this.carried = carried;
            this.parameters = parameters;
            for (X509Certificate certificate : trust) {
                anchorNames.add(certificate.getSubjectX500Principal());
            }
            try {
                this.validator = CertPathValidator.getInstance("PKIX");
            } catch (NoSuchAlgorithmException e) {
                // every Java SE implementation must support the PKIX CertPathValidator ("Java Security Standard
                // Algorithm Names"), so this is a broken platform, not an outcome
                throw new IllegalStateException("PKIX is not available", e);
            }
        }

        /**
         * Searches a valid path that starts with the signer.
         *
         * @param signer the signer certificate
         * @return whether a path validates against the trust anchors
         */
        boolean search(X509Certificate signer) {
            path.add(signer);
            return extend();
        }

        private boolean extend() {
            if (examined >= MAX_CANDIDATES) {
                return false;
            }
            examined++;
            X500Principal issuer = path.getLast().getIssuerX500Principal();
            if (anchorNames.contains(issuer) && validates()) {
                return true;
            }
            if (path.size() >= MAX_PATH_LENGTH) {
                return false;
            }
            for (X509Certificate next : carried) {
                if (next.getSubjectX500Principal().equals(issuer) && !path.contains(next)) {
                    path.add(next);
                    if (extend()) {
                        return true;
                    }
                    path.removeLast();
                }
            }
            return false;
        }

        private boolean validates() {
            try {
                validator.validate(factory.generateCertPath(List.copyOf(path)), parameters);
                return true;
            } catch (CertificateException | CertPathValidatorException | InvalidAlgorithmParameterException _) {
                return false;
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    private static String algorithmName(Map<String, String> names, String oid) throws Rejected {
        String name = names.get(oid);
        if (name == null) {
            throw new Rejected(ALGORITHM_UNSUPPORTED);
        }
        return name;
    }

    /**
     * The fields of a {@code SignerInfo} (RFC 5652, 5.3) the verification needs.
     */
    private static final class SignerInfo {

        private final Der.Element sid;
        private final TimeStampRequests.Algorithm digestAlgorithm;
        private final Der.Element signedAttributes;
        private final TimeStampRequests.Algorithm signatureAlgorithm;
        private final byte[] signature;

        private SignerInfo(Der.Element sid, TimeStampRequests.Algorithm digestAlgorithm, Der.Element signedAttributes,
                TimeStampRequests.Algorithm signatureAlgorithm, byte[] signature) {
            this.sid = sid;
            this.digestAlgorithm = digestAlgorithm;
            this.signedAttributes = signedAttributes;
            this.signatureAlgorithm = signatureAlgorithm;
            this.signature = signature;
        }

        /**
         * Reads a {@code SignerInfo ::= SEQUENCE { version, sid, digestAlgorithm, signedAttrs [0] IMPLICIT OPTIONAL,
         * signatureAlgorithm, signature, unsignedAttrs [1] IMPLICIT OPTIONAL }} (RFC 5652, 5.3). An algorithm
         * identifier with parameters is read here and refused as unsupported by the verification; a malformed one is
         * unreadable.
         */
        static SignerInfo parse(Der.Element element) throws Der.DerException, Rejected {
            List<Der.Element> fields = element.children(Der.TAG_SEQUENCE);
            if (fields.size() < 5 || fields.size() > 7) {
                throw new Der.DerException("signer info malformed");
            }
            fields.getFirst().integer();
            Der.Element sid = fields.get(1);
            TimeStampRequests.Algorithm digest = TimeStampRequests.TstInfo.algorithmIdentifier(fields.get(2));
            // RFC 5652, 5.3: signed attributes MUST be present when the content type is not id-data
            if (fields.get(3).tag() != Der.contextConstructed(0)) {
                throw new Rejected(ATTRIBUTES_MISMATCH);
            }
            if (fields.size() < 6) {
                throw new Der.DerException("signer info malformed");
            }
            TimeStampRequests.Algorithm algorithm = TimeStampRequests.TstInfo.algorithmIdentifier(fields.get(4));
            byte[] signature = fields.get(5).octets();
            if (fields.size() == 7 && fields.get(6).tag() != Der.contextConstructed(1)) {
                throw new Der.DerException("signer info malformed");
            }
            return new SignerInfo(sid, digest, fields.get(3), algorithm, signature);
        }

        TimeStampRequests.Algorithm digestAlgorithm() {
            return digestAlgorithm;
        }

        Der.Element signedAttributes() {
            return signedAttributes;
        }

        TimeStampRequests.Algorithm signatureAlgorithm() {
            return signatureAlgorithm;
        }

        byte[] signature() {
            return signature.clone();
        }

        /**
         * Tells whether the {@code sid} names a certificate: {@code IssuerAndSerialNumber} by issuer distinguished name
         * and serial number, or {@code [0] SubjectKeyIdentifier} by the subject key identifier extension (RFC 5652, 5.3
         * and 10.2.4). The issuer is compared as a name, by {@link X500Principal#equals}, which compares the canonical
         * form, so an equal name in another string encoding matches; a malformed name matches nothing.
         */
        boolean identifies(X509Certificate certificate) {
            try {
                if (sid.tag() == Der.TAG_SEQUENCE) {
                    List<Der.Element> parts = sid.children();
                    return parts.size() == 2
                            && sameName(parts.getFirst().encoded(), certificate.getIssuerX500Principal())
                            && certificate.getSerialNumber().equals(parts.get(1).integer());
                }
                if (sid.tag() == Der.contextPrimitive(0)) {
                    byte[] extension = certificate.getExtensionValue(SUBJECT_KEY_IDENTIFIER);
                    // the extension value is an OCTET STRING holding the DER of the KeyIdentifier, an OCTET STRING
                    return extension != null
                            && Arrays.equals(Der.parse(Der.parse(extension).octets()).octets(), sid.content());
                }
                return false;
            } catch (Der.DerException _) {
                return false;
            }
        }

        private static boolean sameName(byte[] encoded, X500Principal name) {
            try {
                return new X500Principal(encoded).equals(name);
            } catch (IllegalArgumentException _) {
                return false;
            }
        }
    }

    /**
     * The first certificate identifier of a signing certificate attribute: the digest algorithm and the hash of the
     * signer certificate.
     *
     * @param algorithm the JCA name of the hash algorithm
     * @param hash      the hash of the DER of the certificate
     */
    private record EssCertId(String algorithm, byte[] hash) {

        /**
         * Reads {@code SigningCertificate ::= SEQUENCE { certs SEQUENCE OF ESSCertID, policies OPTIONAL }} with
         * {@code ESSCertID ::= SEQUENCE { certHash OCTET STRING, issuerSerial OPTIONAL }}, the hash SHA-1 (RFC 2634,
         * 5.4), or {@code SigningCertificateV2} with {@code ESSCertIDv2 ::= SEQUENCE { hashAlgorithm DEFAULT sha256,
         * certHash, issuerSerial OPTIONAL }} (RFC 5035, 3).
         */
        static EssCertId parse(Der.Element value, boolean v2) throws Der.DerException, Rejected {
            List<Der.Element> attribute = value.children(Der.TAG_SEQUENCE);
            if (attribute.isEmpty()) {
                throw new Der.DerException("signing certificate malformed");
            }
            List<Der.Element> certs = attribute.getFirst().children(Der.TAG_SEQUENCE);
            if (certs.isEmpty()) {
                throw new Rejected(SIGNER_UNKNOWN);
            }
            List<Der.Element> first = certs.getFirst().children(Der.TAG_SEQUENCE);
            if (first.isEmpty()) {
                throw new Der.DerException("certificate identifier malformed");
            }
            if (!v2) {
                return new EssCertId(SHA_1, first.getFirst().octets());
            }
            if (first.getFirst().tag() == Der.TAG_SEQUENCE) {
                if (first.size() < 2) {
                    throw new Der.DerException("certificate identifier malformed");
                }
                return new EssCertId(algorithmName(DIGESTS, TimeStampRequests.TstInfo.algorithm(first.getFirst())),
                        first.get(1).octets());
            }
            return new EssCertId(SHA_256, first.getFirst().octets());
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof EssCertId(var otherAlgorithm, var otherHash) && algorithm.equals(otherAlgorithm)
                    && Arrays.equals(hash, otherHash);
        }

        @Override
        public int hashCode() {
            return 31 * algorithm.hashCode() + Arrays.hashCode(hash);
        }

        @Override
        public String toString() {
            return "EssCertId[algorithm=" + algorithm + "]";
        }
    }

    /**
     * A token that breaks a rule of the verification, carrying the fixed detail of the rule.
     */
    private static final class Rejected extends Exception {

        @Serial
        private static final long serialVersionUID = 1L;

        private final String detail;

        Rejected(String detail) {
            super(detail, null, false, false);
            this.detail = detail;
        }

        String detail() {
            return detail;
        }
    }
}
