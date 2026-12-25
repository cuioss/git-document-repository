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

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;

/**
 * Makes the JVM trust the certificate of a test's HTTPS server for as long as it is open, as an operator does who adds
 * a private certificate authority to the trust store of the JVM.
 * <p>
 * JGit 8.0.0 {@code JDKHttpConnectionFactory} leaves a connection whose certificate is verified at the defaults of the
 * JDK, so the default socket factory of {@link HttpsURLConnection} decides which certificates it accepts. That factory
 * is state of the whole JVM: {@link #close()} restores the one found, and the tests of the module do not run
 * concurrently.
 */
final class TrustedServerCertificate implements AutoCloseable {

    private final SSLSocketFactory previous;

    private TrustedServerCertificate(SSLSocketFactory previous) {
        this.previous = previous;
    }

    /**
     * Trusts the certificates a context trusts.
     *
     * @param context the context of the client side of the test's server
     * @return the handle that restores the earlier trust when closed
     */
    static TrustedServerCertificate trust(SSLContext context) {
        var previous = HttpsURLConnection.getDefaultSSLSocketFactory();
        HttpsURLConnection.setDefaultSSLSocketFactory(context.getSocketFactory());
        return new TrustedServerCertificate(previous);
    }

    @Override
    public void close() {
        HttpsURLConnection.setDefaultSSLSocketFactory(previous);
    }
}
