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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Serial;
import java.math.BigInteger;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.InvalidKeyException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.NoSuchAlgorithmException;
import java.security.NoSuchProviderException;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.SignatureException;
import java.security.cert.CertificateEncodingException;
import java.security.cert.CertificateException;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateFactory;
import java.security.cert.CertificateNotYetValidException;
import java.security.cert.CertificateParsingException;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import javax.security.auth.x500.X500Principal;

import org.jspecify.annotations.Nullable;

/**
 * Test-side certificates, made with the module's own DER writer at run time, so no test resource with a private key is
 * committed: a self-signed CA, an intermediate CA, a timestamping certificate (extended key usage
 * {@code id-kp-timeStamping}, critical, as RFC 3161, 2.3 requires), also with an Authority Information Access URI, with
 * the subject key identifier extension, with a subject alternative name {@code dNSName} or with given subject
 * alternative names (and a view of a certificate whose subject alternative names are replaced or cannot be parsed),
 * with a non-critical extended
 * key usage or a second purpose, or a signer without it, self-signed and self-issued signers (one whose signature does
 * not verify under its own key), and the TLS server certificate of the in-process test authority for the loopback address
 * (or for another address, which the hostname check refuses), with the key store and the {@link SSLContext}s of server
 * and client. For a child JVM it writes a PKCS #12 trust store of one CA ({@link #trustStore(Path, Issued)}) and a CA
 * with its private key ({@link #writeCa(Path, Issued)}, {@link #readCa(Path)}).
 * <p>
 * Two test PKIs exist side by side: the EC one, whose keys are on the curve P-256 and whose certificates are signed with
 * ECDSA and SHA-256, and the RSA one ({@link #rsaCa(String)}, {@link #rsaSigner(Issued, String)}), whose keys are RSA
 * of a given size and whose certificates are signed with {@code sha256WithRSAEncryption}. A certificate is always
 * signed with the algorithm that fits the key of its issuer.
 */
final class TestCertificates {

    /** The object identifier of {@code ecdsa-with-SHA256} (RFC 5758, 3.2). */
    static final String ECDSA_WITH_SHA256 = "1.2.840.10045.4.3.2";

    /** The object identifier of {@code ecdsa-with-SHA384} (RFC 5758, 3.2). */
    static final String ECDSA_WITH_SHA384 = "1.2.840.10045.4.3.3";

    /** The object identifier of {@code ecdsa-with-SHA512} (RFC 5758, 3.2). */
    static final String ECDSA_WITH_SHA512 = "1.2.840.10045.4.3.4";

    /** The object identifier of {@code ecdsa-with-SHA1} (RFC 3279, 2.2.3). */
    static final String ECDSA_WITH_SHA1 = "1.2.840.10045.4.1";

    /** The object identifier of {@code rsaEncryption} (RFC 8017, A.1). */
    static final String RSA_ENCRYPTION = "1.2.840.113549.1.1.1";

    /** The object identifier of {@code md5WithRSAEncryption} (RFC 8017, A.2.4). */
    static final String MD5_WITH_RSA = "1.2.840.113549.1.1.4";

    /** The object identifier of {@code sha1WithRSAEncryption} (RFC 8017, A.2.4). */
    static final String SHA1_WITH_RSA = "1.2.840.113549.1.1.5";

    /** The object identifier of {@code sha256WithRSAEncryption} (RFC 8017, A.2.4). */
    static final String SHA256_WITH_RSA = "1.2.840.113549.1.1.11";

    /** The object identifier of {@code sha384WithRSAEncryption} (RFC 8017, A.2.4). */
    static final String SHA384_WITH_RSA = "1.2.840.113549.1.1.12";

    /** The object identifier of {@code sha512WithRSAEncryption} (RFC 8017, A.2.4). */
    static final String SHA512_WITH_RSA = "1.2.840.113549.1.1.13";

    /** The JCA name of the signature algorithm of the EC test PKI. */
    static final String SIGNATURE_ALGORITHM = "SHA256withECDSA";

    /** The JCA name of the signature algorithm of the RSA test PKI. */
    static final String RSA_SIGNATURE_ALGORITHM = "SHA256withRSA";

    /** The size in bits of the RSA keys of the RSA test PKI. */
    static final int RSA_KEY_SIZE = 2048;

    /** The object identifier of {@code id-kp-timeStamping} (RFC 5280, 4.2.1.12). */
    static final String ID_KP_TIME_STAMPING = "1.3.6.1.5.5.7.3.8";

    /** The object identifier of {@code id-kp-serverAuth} (RFC 5280, 4.2.1.12). */
    static final String ID_KP_SERVER_AUTH = "1.3.6.1.5.5.7.3.1";

    private static final String COMMON_NAME = "2.5.4.3";
    private static final String BASIC_CONSTRAINTS = "2.5.29.19";
    private static final String KEY_USAGE = "2.5.29.15";
    private static final String EXTENDED_KEY_USAGE = "2.5.29.37";
    private static final String SUBJECT_KEY_IDENTIFIER = "2.5.29.14";
    /** The key usage {@code digitalSignature} and {@code nonRepudiation}: one octet 1100 0000, six unused bits. */
    private static final byte[] SIGNING_KEY_USAGE = {6, (byte) 0xC0};
    /** The key usage {@code keyCertSign} and {@code cRLSign}: one octet 0000 0110, one unused bit. */
    private static final byte[] CA_KEY_USAGE = {1, 0x06};
    private static final String SUBJECT_ALT_NAME = "2.5.29.17";
    private static final String AUTHORITY_INFO_ACCESS = "1.3.6.1.5.5.7.1.1";
    private static final String ID_AD_CA_ISSUERS = "1.3.6.1.5.5.7.48.2";
    /** The password of the PKCS #12 files the tests write for a child JVM. */
    static final String STORE_FILE_PASSWORD = "test-store";

    private static final char[] STORE_PASSWORD = STORE_FILE_PASSWORD.toCharArray();
    private static final AtomicLong SERIALS = new AtomicLong(1);
    private static final SecureRandom RANDOM = new SecureRandom();

    private TestCertificates() {
        // static helpers only
    }

    /**
     * A key pair and the certificate issued for its public key.
     *
     * @param keys        the key pair
     * @param certificate the certificate
     */
    record Issued(KeyPair keys, X509Certificate certificate) {
    }

    /**
     * Creates a self-signed CA certificate.
     *
     * @param name the common name
     * @return the CA
     */
    static Issued ca(String name) {
        return ca(name, keyPair());
    }

    /**
     * Creates a self-signed CA certificate of the RSA test PKI, with a key of {@value #RSA_KEY_SIZE} bits.
     *
     * @param name the common name
     * @return the CA, signed with {@code sha256WithRSAEncryption}
     */
    static Issued rsaCa(String name) {
        return ca(name, rsaKeyPair(RSA_KEY_SIZE));
    }

    private static Issued ca(String name, KeyPair keys) {
        byte[] extensions = Der.sequence(
                extension(BASIC_CONSTRAINTS, true, Der.sequence(Der.bool(true))),
                extension(KEY_USAGE, true, Der.tlv(Der.BIT_STRING, CA_KEY_USAGE)));
        return new Issued(keys, sign(name(name), name(name), keys, keys, extensions));
    }

    /**
     * Issues an intermediate CA certificate under a CA.
     *
     * @param issuer the issuing CA
     * @param name   the common name; two intermediates may share it
     * @return the intermediate CA
     */
    static Issued intermediate(Issued issuer, String name) {
        Instant now = Instant.now();
        return intermediate(issuer, name, now.minus(Duration.ofDays(1)), now.plus(Duration.ofDays(30)));
    }

    /**
     * Issues an intermediate CA certificate under a CA with a given validity.
     *
     * @param issuer    the issuing CA
     * @param name      the common name
     * @param notBefore the start of the validity
     * @param notAfter  the end of the validity
     * @return the intermediate CA
     */
    static Issued intermediate(Issued issuer, String name, Instant notBefore, Instant notAfter) {
        KeyPair keys = keyPair();
        byte[] extensions = Der.sequence(
                extension(BASIC_CONSTRAINTS, true, Der.sequence(Der.bool(true))),
                extension(KEY_USAGE, true, Der.tlv(Der.BIT_STRING, CA_KEY_USAGE)));
        return new Issued(keys, sign(name(issuer), name(name), keys, issuer.keys(), extensions, notBefore, notAfter));
    }

    /**
     * Issues a timestamp signer certificate.
     *
     * @param issuer        the issuing CA
     * @param name          the common name
     * @param timeStamping  whether the certificate carries the critical extended key usage {@code id-kp-timeStamping}
     * @return the signer
     */
    static Issued signer(Issued issuer, String name, boolean timeStamping) {
        return signer(issuer, name, timeStamping, SIGNING_KEY_USAGE);
    }

    /**
     * Issues a timestamp signer certificate of the RSA test PKI, with a key of {@value #RSA_KEY_SIZE} bits and the
     * critical extended key usage {@code id-kp-timeStamping}.
     *
     * @param issuer the issuing CA, usually one of {@link #rsaCa(String)}
     * @param name   the common name
     * @return the signer
     */
    static Issued rsaSigner(Issued issuer, String name) {
        return rsaSigner(issuer, name, RSA_KEY_SIZE);
    }

    /**
     * Issues a timestamp signer certificate with an RSA key of a given size and the critical extended key usage
     * {@code id-kp-timeStamping}.
     *
     * @param issuer the issuing CA
     * @param name   the common name
     * @param bits   the size of the modulus in bits, such as 512 for a key the JVM's algorithm constraints disable
     * @return the signer
     */
    static Issued rsaSigner(Issued issuer, String name, int bits) {
        KeyPair keys = rsaKeyPair(bits);
        return new Issued(keys, sign(name(issuer), name(name), keys, issuer.keys(), timeStampingExtensions()));
    }

    /**
     * Creates a self-signed timestamp signer certificate on the curve P-256, with the critical extended key usage
     * {@code id-kp-timeStamping}.
     *
     * @param name the common name, the subject and the issuer
     * @return the signer
     */
    static Issued selfSignedSigner(String name) {
        KeyPair keys = keyPair();
        return selfIssued(name, keys, keys);
    }

    /**
     * Creates a self-signed timestamp signer certificate with an RSA key of a given size and the critical extended key
     * usage {@code id-kp-timeStamping}.
     *
     * @param name the common name, the subject and the issuer
     * @param bits the size of the modulus in bits
     * @return the signer, signed with {@code sha256WithRSAEncryption} by its own key
     */
    static Issued selfSignedRsaSigner(String name, int bits) {
        KeyPair keys = rsaKeyPair(bits);
        return selfIssued(name, keys, keys);
    }

    /**
     * Creates a self-issued timestamp signer certificate (its subject is its issuer, RFC 5280, 6.1) whose signature
     * was made by another key than its own, so it does not verify under the key it certifies.
     *
     * @param name the common name, the subject and the issuer
     * @return the signer, whose key pair is the certified one
     */
    static Issued selfIssuedSignerSignedByOtherKey(String name) {
        return selfIssued(name, keyPair(), keyPair());
    }

    private static Issued selfIssued(String name, KeyPair keys, KeyPair signedBy) {
        return new Issued(keys, sign(name(name), name(name), keys, signedBy, timeStampingExtensions()));
    }

    /**
     * Issues a timestamp signer certificate on the curve P-256 that carries a subject alternative name extension with
     * one {@code dNSName} (RFC 5280, 4.2.1.6) and the critical extended key usage {@code id-kp-timeStamping}.
     *
     * @param issuer  the issuing CA
     * @param name    the common name
     * @param dnsName the {@code dNSName}, ASCII
     * @return the signer
     */
    static Issued signerWithDnsName(Issued issuer, String name, String dnsName) {
        return signerWithAlternativeNames(issuer, name, Der.tlv(Der.contextPrimitive(2), dnsName.getBytes(US_ASCII)));
    }

    /**
     * Issues a timestamp signer certificate on the curve P-256 that carries a subject alternative name extension with
     * given {@code GeneralName}s (RFC 5280, 4.2.1.6) and the critical extended key usage {@code id-kp-timeStamping}.
     *
     * @param issuer       the issuing CA
     * @param name         the common name
     * @param generalNames the DER of each {@code GeneralName}, in order
     * @return the signer
     */
    static Issued signerWithAlternativeNames(Issued issuer, String name, byte[]... generalNames) {
        KeyPair keys = keyPair();
        return new Issued(keys, sign(name(issuer), name(name), keys, issuer.keys(), Der.sequence(
                extension(KEY_USAGE, true, Der.tlv(Der.BIT_STRING, SIGNING_KEY_USAGE)),
                extension(EXTENDED_KEY_USAGE, true, Der.sequence(Der.oid(ID_KP_TIME_STAMPING))),
                extension(SUBJECT_ALT_NAME, false, Der.sequence(generalNames)))));
    }

    /**
     * Issues a timestamp signer certificate on the curve P-256 whose subject is the empty {@code Name} and whose names
     * are all in a critical subject alternative name extension, as RFC 5280, 4.1.2.6 asks of a subject named only
     * there, with the critical extended key usage {@code id-kp-timeStamping}.
     *
     * @param issuer       the issuing CA
     * @param generalNames the DER of each {@code GeneralName}, in order
     * @return the signer
     */
    static Issued signerWithEmptySubject(Issued issuer, byte[]... generalNames) {
        KeyPair keys = keyPair();
        return new Issued(keys, sign(name(issuer), Der.sequence(), keys, issuer.keys(), Der.sequence(
                extension(KEY_USAGE, true, Der.tlv(Der.BIT_STRING, SIGNING_KEY_USAGE)),
                extension(EXTENDED_KEY_USAGE, true, Der.sequence(Der.oid(ID_KP_TIME_STAMPING))),
                extension(SUBJECT_ALT_NAME, true, Der.sequence(generalNames)))));
    }

    /**
     * Returns a view of a certificate that answers every call as the certificate does, except
     * {@link X509Certificate#getSubjectAlternativeNames()}, which returns the given entries, in the form of that
     * method: a list of the type and the value. The entries need not be any a parsed certificate could yield, such as a
     * type outside 0 to 8 or a value of the wrong class.
     *
     * @param certificate      the certificate
     * @param alternativeNames the entries to return
     * @return the view
     */
    static X509Certificate withAlternativeNames(X509Certificate certificate, List<List<?>> alternativeNames) {
        List<List<?>> entries = List.copyOf(alternativeNames);
        return new AlternativeNamesView(certificate, () -> entries, null);
    }

    /**
     * Returns a view of a certificate that answers every call as the certificate does, except
     * {@link X509Certificate#getSubjectAlternativeNames()}, which throws {@link CertificateParsingException} as for an
     * extension that cannot be parsed.
     *
     * @param certificate the certificate
     * @return the view
     */
    static X509Certificate withUnparseableAlternativeNames(X509Certificate certificate) {
        return new AlternativeNamesView(certificate, () -> {
            throw new CertificateParsingException("the subject alternative names cannot be parsed");
        }, null);
    }

    /**
     * Returns a view of a certificate that answers every call as the certificate does, its subject alternative names
     * included, except {@link X509Certificate#getExtensionValue(String)} for the subject alternative name extension,
     * which returns the given octets.
     *
     * @param certificate    the certificate
     * @param extensionValue the octets to return as the DER of the extension's {@code extnValue}
     * @return the view
     */
    static X509Certificate withAlternativeNameExtension(X509Certificate certificate, byte[] extensionValue) {
        return new AlternativeNamesView(certificate, certificate::getSubjectAlternativeNames, extensionValue.clone());
    }

    private static byte[] timeStampingExtensions() {
        return Der.sequence(
                extension(KEY_USAGE, true, Der.tlv(Der.BIT_STRING, SIGNING_KEY_USAGE)),
                extension(EXTENDED_KEY_USAGE, true, Der.sequence(Der.oid(ID_KP_TIME_STAMPING))));
    }

    /**
     * Issues a timestamp signer certificate that carries the subject key identifier extension (RFC 5280, 4.2.1.2) and
     * the critical extended key usage {@code id-kp-timeStamping}.
     *
     * @param issuer        the issuing CA
     * @param name          the common name
     * @param keyIdentifier the octets of the {@code KeyIdentifier}
     * @return the signer
     */
    static Issued signerWithKeyIdentifier(Issued issuer, String name, byte[] keyIdentifier) {
        KeyPair keys = keyPair();
        return new Issued(keys, sign(name(issuer), name(name), keys, issuer.keys(), Der.sequence(
                extension(KEY_USAGE, true, Der.tlv(Der.BIT_STRING, SIGNING_KEY_USAGE)),
                extension(EXTENDED_KEY_USAGE, true, Der.sequence(Der.oid(ID_KP_TIME_STAMPING))),
                extension(SUBJECT_KEY_IDENTIFIER, false, Der.octetString(keyIdentifier)))));
    }

    /**
     * Issues a signer certificate whose subject key identifier extension holds a given value in place of the
     * {@code KeyIdentifier}, such as one that is no OCTET STRING.
     *
     * @param issuer the issuing CA
     * @param name   the common name
     * @param value  the DER the extension holds
     * @return the signer
     */
    static Issued signerWithKeyIdentifierExtension(Issued issuer, String name, byte[] value) {
        KeyPair keys = keyPair();
        return new Issued(keys, sign(name(issuer), name(name), keys, issuer.keys(), Der.sequence(
                extension(KEY_USAGE, true, Der.tlv(Der.BIT_STRING, SIGNING_KEY_USAGE)),
                extension(EXTENDED_KEY_USAGE, true, Der.sequence(Der.oid(ID_KP_TIME_STAMPING))),
                extension(SUBJECT_KEY_IDENTIFIER, false, value))));
    }

    /**
     * Issues a signer certificate with a given extended key usage extension, such as one that is not critical or one
     * that carries a purpose beside {@code id-kp-timeStamping}.
     *
     * @param issuer   the issuing CA
     * @param name     the common name
     * @param critical whether the extended key usage extension is critical
     * @param purposes the dotted object identifiers of the purposes, in order
     * @return the signer
     */
    static Issued signerWithExtendedKeyUsage(Issued issuer, String name, boolean critical, String... purposes) {
        KeyPair keys = keyPair();
        List<byte[]> encoded = new ArrayList<>();
        for (String purpose : purposes) {
            encoded.add(Der.oid(purpose));
        }
        return new Issued(keys, sign(name(issuer), name(name), keys, issuer.keys(), Der.sequence(
                extension(KEY_USAGE, true, Der.tlv(Der.BIT_STRING, SIGNING_KEY_USAGE)),
                extension(EXTENDED_KEY_USAGE, critical, Der.sequence(encoded.toArray(byte[][]::new))))));
    }

    /** The key usage {@code keyEncipherment} alone (bit 2): one octet 0010 0000, five unused bits. */
    static final byte[] KEY_ENCIPHERMENT_ONLY = {5, 0x20};

    /**
     * Issues a timestamp signer certificate with a given key usage.
     *
     * @param issuer       the issuing CA
     * @param name         the common name
     * @param timeStamping whether the certificate carries the critical extended key usage {@code id-kp-timeStamping}
     * @param keyUsage     the content of the key usage BIT STRING: the number of unused bits, then the bits
     * @return the signer
     */
    static Issued signer(Issued issuer, String name, boolean timeStamping, byte[] keyUsage) {
        KeyPair keys = keyPair();
        List<byte[]> extensions = new ArrayList<>();
        extensions.add(extension(KEY_USAGE, true, Der.tlv(Der.BIT_STRING, keyUsage)));
        if (timeStamping) {
            extensions.add(extension(EXTENDED_KEY_USAGE, true, Der.sequence(Der.oid(ID_KP_TIME_STAMPING))));
        }
        return new Issued(keys, sign(name(issuer), name(name), keys, issuer.keys(),
                Der.sequence(extensions.toArray(byte[][]::new))));
    }

    /**
     * Issues a timestamp signer certificate that names the certificate of its issuer in the Authority Information
     * Access extension: one {@code AccessDescription} of the method {@code id-ad-caIssuers} with a
     * {@code uniformResourceIdentifier} (RFC 5280, 4.2.2.1).
     *
     * @param issuer    the issuing CA
     * @param name      the common name
     * @param caIssuers the URI under which the certificate of the issuer is served
     * @return the signer, with the critical extended key usage {@code id-kp-timeStamping}
     */
    static Issued signer(Issued issuer, String name, URI caIssuers) {
        KeyPair keys = keyPair();
        byte[] location = Der.tlv(Der.contextPrimitive(6), caIssuers.toString().getBytes(US_ASCII));
        byte[] extensions = Der.sequence(
                extension(KEY_USAGE, true, Der.tlv(Der.BIT_STRING, SIGNING_KEY_USAGE)),
                extension(EXTENDED_KEY_USAGE, true, Der.sequence(Der.oid(ID_KP_TIME_STAMPING))),
                extension(AUTHORITY_INFO_ACCESS, false,
                        Der.sequence(Der.sequence(Der.oid(ID_AD_CA_ISSUERS), location))));
        return new Issued(keys, sign(name(issuer), name(name), keys, issuer.keys(), extensions));
    }

    /**
     * Issues the TLS server certificate of the loopback address {@code 127.0.0.1}.
     *
     * @param issuer the issuing CA
     * @return the TLS certificate
     */
    static Issued tls(Issued issuer) {
        return tls(issuer, new byte[]{127, 0, 0, 1});
    }

    /**
     * Issues a TLS server certificate whose only subject alternative name is a given IPv4 address, such as
     * {@code 127.0.0.2} for a certificate that does not name the loopback address the test authority listens on.
     *
     * @param issuer    the issuing CA
     * @param ipAddress the four octets of the {@code iPAddress} (RFC 5280, 4.2.1.6)
     * @return the TLS certificate
     */
    static Issued tls(Issued issuer, byte[] ipAddress) {
        KeyPair keys = keyPair();
        byte[] alternative = Der.tlv(Der.contextPrimitive(7), ipAddress.clone());
        byte[] extensions = Der.sequence(
                extension(SUBJECT_ALT_NAME, false, Der.sequence(alternative)),
                extension(EXTENDED_KEY_USAGE, false, Der.sequence(Der.oid(ID_KP_SERVER_AUTH))));
        return new Issued(keys, sign(name(issuer), name("test authority tls"), keys, issuer.keys(), extensions));
    }

    /**
     * Writes a PKCS #12 trust store holding the certificate of one CA as a trusted entry, for a JVM started with
     * {@code -Djavax.net.ssl.trustStore}.
     *
     * @param file the file to write
     * @param ca   the CA to trust
     * @return the file
     * @throws IOException if the file cannot be written
     */
    static Path trustStore(Path file, Issued ca) throws IOException {
        try {
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(null, null);
            store.setCertificateEntry("ca", ca.certificate());
            try (OutputStream out = Files.newOutputStream(file)) {
                store.store(out, STORE_FILE_PASSWORD.toCharArray());
            }
            return file;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("the trust store cannot be written", e);
        }
    }

    /**
     * Writes a CA with its private key to a PKCS #12 key store, so a child JVM can issue certificates under the same
     * CA ({@link #readCa(Path)}).
     *
     * @param file the file to write
     * @param ca   the CA
     * @return the file
     * @throws IOException if the file cannot be written
     */
    static Path writeCa(Path file, Issued ca) throws IOException {
        try {
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(null, null);
            store.setKeyEntry("ca", ca.keys().getPrivate(), STORE_FILE_PASSWORD.toCharArray(),
                    new X509Certificate[]{ca.certificate()});
            try (OutputStream out = Files.newOutputStream(file)) {
                store.store(out, STORE_FILE_PASSWORD.toCharArray());
            }
            return file;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("the CA cannot be written", e);
        }
    }

    /**
     * Reads a CA written by {@link #writeCa(Path, Issued)}.
     *
     * @param file the file
     * @return the CA with its key pair
     * @throws IOException if the file cannot be read
     */
    static Issued readCa(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(in, STORE_FILE_PASSWORD.toCharArray());
            var certificate = (X509Certificate) store.getCertificate("ca");
            var key = (PrivateKey) store.getKey("ca", STORE_FILE_PASSWORD.toCharArray());
            return new Issued(new KeyPair(certificate.getPublicKey(), key), certificate);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("the CA cannot be read", e);
        }
    }

    /**
     * Encodes certificates as PEM, one block after another.
     *
     * @param certificates the certificates
     * @return the PEM text
     */
    static String pem(X509Certificate... certificates) {
        var text = new StringBuilder();
        var encoder = Base64.getMimeEncoder(64, "\n".getBytes(US_ASCII));
        for (X509Certificate certificate : certificates) {
            try {
                text.append("-----BEGIN CERTIFICATE-----\n")
                        .append(encoder.encodeToString(certificate.getEncoded()))
                        .append("\n-----END CERTIFICATE-----\n");
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException("the certificate cannot be encoded", e);
            }
        }
        return text.toString();
    }

    /**
     * Creates the server context of the test authority.
     *
     * @param tls    the TLS certificate
     * @param issuer its CA
     * @return the context
     */
    static SSLContext serverContext(Issued tls, Issued issuer) {
        try {
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(null, null);
            store.setKeyEntry("tls", tls.keys().getPrivate(), STORE_PASSWORD,
                    new X509Certificate[]{tls.certificate(), issuer.certificate()});
            KeyManagerFactory keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            keyManagers.init(store, STORE_PASSWORD);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(keyManagers.getKeyManagers(), null, RANDOM);
            return context;
        } catch (GeneralSecurityException | IOException e) {
            throw new IllegalStateException("the server context cannot be created", e);
        }
    }

    /**
     * Creates a client context that trusts one CA only.
     *
     * @param issuer the CA
     * @return the context
     */
    static SSLContext clientContext(Issued issuer) {
        try {
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(null, null);
            store.setCertificateEntry("ca", issuer.certificate());
            TrustManagerFactory trustManagers = TrustManagerFactory
                    .getInstance(TrustManagerFactory.getDefaultAlgorithm());
            trustManagers.init(store);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, trustManagers.getTrustManagers(), RANDOM);
            return context;
        } catch (GeneralSecurityException | IOException e) {
            throw new IllegalStateException("the client context cannot be created", e);
        }
    }

    /**
     * Signs data with SHA-256 and the signature function of the key: ECDSA for an EC key, RSA PKCS #1 v1.5 for an RSA
     * key.
     *
     * @param keys the signing key pair
     * @param data the data
     * @return the signature, DER for ECDSA
     */
    static byte[] signature(KeyPair keys, byte[] data) {
        return signature(keys, isRsa(keys) ? RSA_SIGNATURE_ALGORITHM : SIGNATURE_ALGORITHM, data);
    }

    /**
     * Signs data with a named signature algorithm.
     *
     * @param keys      the signing key pair
     * @param algorithm the JCA name of the signature algorithm, such as {@code SHA384withRSA}
     * @param data      the data
     * @return the signature
     */
    static byte[] signature(KeyPair keys, String algorithm, byte[] data) {
        try {
            Signature signer = Signature.getInstance(algorithm);
            signer.initSign(keys.getPrivate());
            signer.update(data);
            return signer.sign();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("the data cannot be signed", e);
        }
    }

    /**
     * Returns the encoded name of a certificate's subject.
     *
     * @param issued the certificate
     * @return the DER of the subject name
     */
    static byte[] name(Issued issued) {
        return issued.certificate().getSubjectX500Principal().getEncoded();
    }

    private static byte[] name(String commonName) {
        return Der.sequence(Der.setOf(Der.sequence(Der.oid(COMMON_NAME), Der.utf8String(commonName))));
    }

    /**
     * Tells whether a key pair is RSA.
     *
     * @param keys the key pair
     * @return whether its algorithm is RSA
     */
    static boolean isRsa(KeyPair keys) {
        return "RSA".equals(keys.getPrivate().getAlgorithm());
    }

    /**
     * Creates an RSA key pair.
     *
     * @param bits the size of the modulus in bits
     * @return the key pair
     */
    static KeyPair rsaKeyPair(int bits) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(bits, RANDOM);
            return generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("no RSA key pair", e);
        }
    }

    private static byte[] extension(String oid, boolean critical, byte[] value) {
        return critical
                ? Der.sequence(Der.oid(oid), Der.bool(true), Der.octetString(value))
                : Der.sequence(Der.oid(oid), Der.octetString(value));
    }

    private static X509Certificate sign(byte[] issuer, byte[] subject, KeyPair subjectKeys, KeyPair issuerKeys,
            byte[] extensions) {
        Instant now = Instant.now();
        return sign(issuer, subject, subjectKeys, issuerKeys, extensions, now.minus(Duration.ofDays(1)),
                now.plus(Duration.ofDays(30)));
    }

    private static X509Certificate sign(byte[] issuer, byte[] subject, KeyPair subjectKeys, KeyPair issuerKeys,
            byte[] extensions, Instant notBefore, Instant notAfter) {
        // RFC 5758, 3.2: ecdsa-with-SHA256 has absent parameters; RFC 4055, 5: sha256WithRSAEncryption has NULL
        byte[] algorithm = isRsa(issuerKeys)
                ? Der.sequence(Der.oid(SHA256_WITH_RSA), Der.nullValue())
                : Der.sequence(Der.oid(ECDSA_WITH_SHA256));
        byte[] tbs = Der.sequence(
                Der.explicit(0, Der.integer(2)),
                Der.integer(BigInteger.valueOf(SERIALS.getAndIncrement())),
                algorithm,
                issuer,
                Der.sequence(Der.utcTime(notBefore), Der.utcTime(notAfter)),
                subject,
                subjectKeys.getPublic().getEncoded(),
                Der.explicit(3, extensions));
        byte[] certificate = Der.sequence(tbs, algorithm, Der.bitString(signature(issuerKeys, tbs)));
        try {
            return (X509Certificate) CertificateFactory.getInstance("X.509")
                    .generateCertificate(new ByteArrayInputStream(certificate));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("the generated certificate cannot be read", e);
        }
    }

    private static KeyPair keyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"), RANDOM);
            return generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("no EC key pair", e);
        }
    }

    /** The answer of a view to {@link X509Certificate#getSubjectAlternativeNames()}. */
    @FunctionalInterface
    private interface AlternativeNames {

        @Nullable
        Collection<List<?>> get() throws CertificateParsingException;
    }

    /**
     * A certificate that delegates every call to another one, except the subject alternative names, answered by a
     * given source, and, when given, the value of the subject alternative name extension.
     */
    private static final class AlternativeNamesView extends X509Certificate {

        @Serial
        private static final long serialVersionUID = 1L;

        private final transient X509Certificate certificate;
        private final transient AlternativeNames alternativeNames;
        private final byte @Nullable [] alternativeNameExtension;

        private AlternativeNamesView(X509Certificate certificate, AlternativeNames alternativeNames,
                byte @Nullable [] alternativeNameExtension) {
            this.certificate = certificate;
            this.alternativeNames = alternativeNames;
            this.alternativeNameExtension = alternativeNameExtension;
        }

        @Override
        public @Nullable Collection<List<?>> getSubjectAlternativeNames() throws CertificateParsingException {
            return alternativeNames.get();
        }

        @Override
        public byte[] getEncoded() throws CertificateEncodingException {
            return certificate.getEncoded();
        }

        @Override
        public void verify(PublicKey key) throws CertificateException, NoSuchAlgorithmException, InvalidKeyException,
                NoSuchProviderException, SignatureException {
            certificate.verify(key);
        }

        @Override
        public void verify(PublicKey key, String sigProvider) throws CertificateException, NoSuchAlgorithmException,
                InvalidKeyException, NoSuchProviderException, SignatureException {
            certificate.verify(key, sigProvider);
        }

        @Override
        public void verify(PublicKey key, Provider sigProvider) throws CertificateException, NoSuchAlgorithmException,
                InvalidKeyException, SignatureException {
            certificate.verify(key, sigProvider);
        }

        @Override
        public String toString() {
            return "a view of a test certificate with replaced subject alternative names";
        }

        @Override
        public PublicKey getPublicKey() {
            return certificate.getPublicKey();
        }

        @Override
        public boolean hasUnsupportedCriticalExtension() {
            return certificate.hasUnsupportedCriticalExtension();
        }

        @Override
        public Set<String> getCriticalExtensionOIDs() {
            return certificate.getCriticalExtensionOIDs();
        }

        @Override
        public Set<String> getNonCriticalExtensionOIDs() {
            return certificate.getNonCriticalExtensionOIDs();
        }

        @Override
        public byte @Nullable [] getExtensionValue(String oid) {
            if (alternativeNameExtension != null && SUBJECT_ALT_NAME.equals(oid)) {
                return alternativeNameExtension.clone();
            }
            return certificate.getExtensionValue(oid);
        }

        @Override
        public void checkValidity() throws CertificateExpiredException, CertificateNotYetValidException {
            certificate.checkValidity();
        }

        @Override
        public void checkValidity(Date date) throws CertificateExpiredException, CertificateNotYetValidException {
            certificate.checkValidity(date);
        }

        @Override
        public int getVersion() {
            return certificate.getVersion();
        }

        @Override
        public BigInteger getSerialNumber() {
            return certificate.getSerialNumber();
        }

        @Override
        @SuppressWarnings("deprecation")
        public Principal getIssuerDN() {
            return certificate.getIssuerDN();
        }

        @Override
        public X500Principal getIssuerX500Principal() {
            return certificate.getIssuerX500Principal();
        }

        @Override
        @SuppressWarnings("deprecation")
        public Principal getSubjectDN() {
            return certificate.getSubjectDN();
        }

        @Override
        public X500Principal getSubjectX500Principal() {
            return certificate.getSubjectX500Principal();
        }

        @Override
        public Date getNotBefore() {
            return certificate.getNotBefore();
        }

        @Override
        public Date getNotAfter() {
            return certificate.getNotAfter();
        }

        @Override
        public byte[] getTBSCertificate() throws CertificateEncodingException {
            return certificate.getTBSCertificate();
        }

        @Override
        public byte[] getSignature() {
            return certificate.getSignature();
        }

        @Override
        public String getSigAlgName() {
            return certificate.getSigAlgName();
        }

        @Override
        public String getSigAlgOID() {
            return certificate.getSigAlgOID();
        }

        @Override
        public byte @Nullable [] getSigAlgParams() {
            return certificate.getSigAlgParams();
        }

        @Override
        public boolean @Nullable [] getIssuerUniqueID() {
            return certificate.getIssuerUniqueID();
        }

        @Override
        public boolean @Nullable [] getSubjectUniqueID() {
            return certificate.getSubjectUniqueID();
        }

        @Override
        public boolean @Nullable [] getKeyUsage() {
            return certificate.getKeyUsage();
        }

        @Override
        public @Nullable List<String> getExtendedKeyUsage() throws CertificateParsingException {
            return certificate.getExtendedKeyUsage();
        }

        @Override
        public int getBasicConstraints() {
            return certificate.getBasicConstraints();
        }
    }
}
