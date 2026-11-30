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

import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Properties;


import de.cuioss.git.document.store.StoreResult;
import org.eclipse.jgit.lib.ObjectId;

/**
 * The main class of the child JVM of {@code ProductionTransportTest}: it is started with
 * {@code -Djavax.net.ssl.trustStore} naming a PKCS #12 trust store that holds the test CA, so the JVM default trust,
 * which the shared client of {@link SharedHttpClient} uses, trusts that CA and nothing the test JVM set up.
 * <p>
 * It builds every provider through the public {@link Rfc3161AnchorProvider#from(Map)}, so each request runs on the
 * production transport path: the one shared cui-http client, the JVM default trust, the check of the host name. It
 * obtains a token from four in-process authorities on the loopback address {@code 127.0.0.1}:
 * <ol>
 * <li>{@value #NAMED}: its TLS certificate names {@code 127.0.0.1} and chains to the trusted CA;</li>
 * <li>{@value #OTHER_HOST}: its TLS certificate chains to the trusted CA but names {@code 127.0.0.2}, so the check of
 * the host name refuses it;</li>
 * <li>{@value #UNTRUSTED}: its TLS certificate names {@code 127.0.0.1} but chains to a CA outside the trust store;</li>
 * <li>{@value #SECOND_NAMED}: trusted and named like the first, on a port of its own and asked last, so the shared
 * client, built with the URL of the first authority, sends to a URL other than the one it was built with.</li>
 * </ol>
 * For each it writes the outcome, the detail and the number of HTTP exchanges the authority handled, as properties to
 * the file named by the first argument. The second argument names the CA written by
 * {@link TestCertificates#writeCa(Path, TestCertificates.Issued)}, the third a directory for the PEM file of
 * {@code timestamp.trust}.
 */
final class ProductionTransportProbe {

    /** The case of the authority whose TLS certificate names the loopback address. */
    static final String NAMED = "named";

    /** The case of the authority whose TLS certificate names another address. */
    static final String OTHER_HOST = "other-host";

    /** The case of the authority whose TLS certificate chains to a CA outside the trust store. */
    static final String UNTRUSTED = "untrusted";

    /** The case of a second trusted, correctly named authority, asked after the negative cases. */
    static final String SECOND_NAMED = "second-named";

    /** The suffix of the property of the outcome of a case. */
    static final String OUTCOME = ".outcome";

    /** The suffix of the property of the detail of a case. */
    static final String DETAIL = ".detail";

    /** The suffix of the property of the number of HTTP exchanges the authority of a case handled. */
    static final String CALLS = ".calls";

    private ProductionTransportProbe() {
        // main class only
    }

    /**
     * Runs the probe.
     *
     * @param args the path of the report file, the path of the CA key store and a directory for the trust file
     * @throws IOException if an authority cannot be bound, or a file cannot be read or written
     */
    public static void main(String[] args) throws IOException {
        Path report = Path.of(args[0]);
        var ca = TestCertificates.readCa(Path.of(args[1]));
        Path trust = Files.writeString(Path.of(args[2]).resolve("timestamp-trust.pem"),
                TestCertificates.pem(ca.certificate()), US_ASCII);
        var signer = TestCertificates.signer(ca, "probe tsa", true);
        var otherCa = TestCertificates.ca("probe ca outside the trust store");

        var properties = new Properties();
        run(properties, NAMED, new TestTimestampAuthority(TestCertificates.tls(ca), ca, signer), trust);
        run(properties, OTHER_HOST, new TestTimestampAuthority(TestCertificates.tls(ca, new byte[]{127, 0, 0, 2}),
                ca, signer), trust);
        run(properties, UNTRUSTED, new TestTimestampAuthority(TestCertificates.tls(otherCa), otherCa, signer), trust);
        run(properties, SECOND_NAMED, new TestTimestampAuthority(TestCertificates.tls(ca), ca, signer), trust);
        try (Writer writer = Files.newBufferedWriter(report)) {
            properties.store(writer, null);
        }
    }

    private static void run(Properties properties, String name, TestTimestampAuthority authority, Path trust) {
        try (authority) {
            StoreResult<Rfc3161AnchorProvider> built = Rfc3161AnchorProvider.from(Map.of("timestamp", Map.of(
                    "url", authority.url().toString(), "trust", List.of(trust.toString()))));
            if (!built.isOk()) {
                properties.setProperty(name + OUTCOME, "NOT_BUILT");
                properties.setProperty(name + DETAIL, String.valueOf(built.detail()));
                return;
            }
            ObjectId subject = ObjectId.fromRaw(TimeStampRequests.sha256(name.getBytes(US_ASCII)));
            var obtained = built.value().obtain("documents", subject, Instant.now(), new byte[0]);
            properties.setProperty(name + OUTCOME, String.valueOf(obtained.outcome()));
            properties.setProperty(name + DETAIL, String.valueOf(obtained.detail()));
            properties.setProperty(name + CALLS, Long.toString(authority.calls()));
        }
    }
}
