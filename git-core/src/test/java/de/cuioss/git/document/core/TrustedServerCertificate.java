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
package de.cuioss.git.document.core;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;


import mockwebserver3.MockWebServer;
import okhttp3.tls.HandshakeCertificates;
import okhttp3.tls.HeldCertificate;
import org.jspecify.annotations.Nullable;

/**
 * Makes the JVM trust the certificate of a test's HTTPS server for as long as it is open, as an operator does who adds
 * a private certificate authority to the trust store of the JVM: it points the system properties of that trust store
 * ({@code javax.net.ssl.trustStore} and its password and type) at a temporary store that holds the certificate.
 * <p>
 * The transport trusts that store and no default of the process ({@link TransferDeadline}), so replacing the default
 * socket factory of {@code HttpsURLConnection} would change nothing. The properties are state of the whole JVM:
 * {@link #close()} restores what it found, and the tests of the module do not run concurrently.
 */
final class TrustedServerCertificate implements AutoCloseable {

    private static final String STORE = "javax.net.ssl.trustStore";

    private static final String STORE_PASSWORD = "javax.net.ssl.trustStorePassword";

    private static final String STORE_TYPE = "javax.net.ssl.trustStoreType";

    private static final String PKCS12 = "PKCS12";

    private final Map<String, @Nullable String> previous = new HashMap<>();

    private final Path store;

    private TrustedServerCertificate(Path store, String password) {
        this.store = store;
        set(STORE, store.toString());
        set(STORE_PASSWORD, password);
        set(STORE_TYPE, PKCS12);
    }

    private void set(String property, String value) {
        previous.put(property, System.setProperty(property, value));
    }

    /**
     * Trusts the certificate the test's server presents.
     *
     * @param server  the started HTTPS server of the test
     * @param context a context that trusts the certificate of the server
     * @return the handle that restores the earlier trust when closed
     */
    static TrustedServerCertificate trust(MockWebServer server, SSLContext context) {
        return trust(presentedBy(server, context));
    }

    /**
     * Trusts certificates.
     *
     * @param certificates the certificates of the test's servers
     * @return the handle that restores the earlier trust when closed
     */
    static TrustedServerCertificate trust(X509Certificate... certificates) {
        String password = UUID.randomUUID().toString();
        try {
            KeyStore trusted = KeyStore.getInstance(PKCS12);
            trusted.load(null, null);
            for (int index = 0; index < certificates.length; index++) {
                trusted.setCertificateEntry("server-" + index, certificates[index]);
            }
            Path store = Files.createTempFile("trusted-server", ".p12");
            try (OutputStream out = Files.newOutputStream(store)) {
                trusted.store(out, password.toCharArray());
            }
            return new TrustedServerCertificate(store, password);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Issues a certificate for a server of a test.
     *
     * @param host the host name the certificate is for
     * @return the certificate with its key
     */
    static HeldCertificate issue(String host) {
        return new HeldCertificate.Builder().addSubjectAlternativeName(host).build();
    }

    /**
     * Returns the sockets of a server that presents a certificate.
     *
     * @param certificate the certificate with its key
     * @return the socket factory of the server
     */
    static SSLSocketFactory serving(HeldCertificate certificate) {
        return new HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory();
    }

    /**
     * Returns a context that accepts every certificate of a host.
     *
     * @param host the host name
     * @return the context
     */
    static SSLContext acceptingAll(String host) {
        return new HandshakeCertificates.Builder().addInsecureHost(host).build().sslContext();
    }

    /**
     * Returns the certificate a server presents. The handshake ends before any request, so the server counts none.
     *
     * @param server  the started HTTPS server of the test
     * @param context a context that trusts the certificate of the server
     * @return the certificate
     */
    static X509Certificate presentedBy(MockWebServer server, SSLContext context) {
        try (SSLSocket client = (SSLSocket) context.getSocketFactory()
                     .createSocket(InetAddress.getLoopbackAddress(), server.getPort())) {
            client.startHandshake();
            return (X509Certificate) client.getSession().getPeerCertificates()[0];
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void close() {
        previous.forEach((property, value) -> {
            if (value == null) {
                System.clearProperty(property);
            } else {
                System.setProperty(property, value);
            }
        });
        try {
            Files.deleteIfExists(store);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
