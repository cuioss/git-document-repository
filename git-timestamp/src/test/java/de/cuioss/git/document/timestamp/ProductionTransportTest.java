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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Properties;

import de.cuioss.git.document.store.StoreOutcome;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-TSA-1: the production transport path of a provider built through the public
 * {@link Rfc3161AnchorProvider#from(java.util.Map)}: the one shared cui-http client with the JVM default trust and the
 * check of the host name. The JVM default trust is read once per JVM, so the case runs in a JVM of its own
 * ({@link ProductionTransportProbe}), started with {@code -Djavax.net.ssl.trustStore} naming a PKCS #12 trust store that
 * holds the test CA. No network beyond the loopback address is used.
 */
@DisplayName("GDR-TSA-1: the production transport path")
class ProductionTransportTest {

    private static final long CHILD_TIMEOUT_SECONDS = 120;

    @TempDir
    Path directory;

    @Test
    @DisplayName("GDR-TSA-1: the shared client uses the JVM default trust, checks the host name, maps TLS failures")
    void shouldRunProductionTransportPath() throws Exception {
        var ca = TestCertificates.ca("production ca");
        Path trustStore = TestCertificates.trustStore(directory.resolve("trust.p12"), ca);
        Path caStore = TestCertificates.writeCa(directory.resolve("ca.p12"), ca);
        Path report = directory.resolve("report.properties");
        Path output = directory.resolve("child.log");
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        Process child = new ProcessBuilder(java.toString(),
                "-Djavax.net.ssl.trustStore=" + trustStore,
                "-Djavax.net.ssl.trustStoreType=PKCS12",
                "-Djavax.net.ssl.trustStorePassword=" + TestCertificates.STORE_FILE_PASSWORD,
                "-cp", System.getProperty("java.class.path"), ProductionTransportProbe.class.getName(),
                report.toString(), caStore.toString(), directory.toString())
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
                () -> assertEquals(StoreOutcome.OK.toString(), outcome(properties, ProductionTransportProbe.NAMED),
                        () -> "a token from the authority named by its certificate: " + properties),
                () -> assertEquals("1", calls(properties, ProductionTransportProbe.NAMED), "one exchange"),
                () -> assertEquals(StoreOutcome.UNAVAILABLE.toString(),
                        outcome(properties, ProductionTransportProbe.OTHER_HOST),
                        () -> "a certificate naming another address: " + properties),
                () -> assertEquals(TimestampTransport.UNREACHABLE + ": SSLHandshakeException",
                        detail(properties, ProductionTransportProbe.OTHER_HOST), "detail of another address"),
                () -> assertEquals("0", calls(properties, ProductionTransportProbe.OTHER_HOST),
                        "no exchange past the failed host name check"),
                () -> assertEquals(StoreOutcome.UNAVAILABLE.toString(),
                        outcome(properties, ProductionTransportProbe.UNTRUSTED),
                        () -> "a certificate of a CA outside the trust store: " + properties),
                () -> assertEquals(TimestampTransport.UNREACHABLE + ": SSLHandshakeException",
                        detail(properties, ProductionTransportProbe.UNTRUSTED), "detail of the untrusted CA"),
                () -> assertEquals("0", calls(properties, ProductionTransportProbe.UNTRUSTED),
                        "no exchange past the failed TLS handshake"),
                () -> assertEquals(StoreOutcome.OK.toString(),
                        outcome(properties, ProductionTransportProbe.SECOND_NAMED),
                        () -> "a token from a second authority, not the URL the client was built with: " + properties),
                () -> assertEquals("1", calls(properties, ProductionTransportProbe.SECOND_NAMED),
                        "one exchange with the second authority"));
    }

    private static String outcome(Properties properties, String name) {
        return properties.getProperty(name + ProductionTransportProbe.OUTCOME);
    }

    private static String detail(Properties properties, String name) {
        return properties.getProperty(name + ProductionTransportProbe.DETAIL);
    }

    private static String calls(Properties properties, String name) {
        return properties.getProperty(name + ProductionTransportProbe.CALLS);
    }

    private static String readQuietly(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            return "(the output cannot be read: " + e.getMessage() + ")";
        }
    }
}
