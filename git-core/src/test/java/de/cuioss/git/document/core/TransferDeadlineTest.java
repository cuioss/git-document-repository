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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLSocket;


import okhttp3.tls.HandshakeCertificates;
import okhttp3.tls.HeldCertificate;
import org.eclipse.jgit.lib.ProgressMonitor;
import org.eclipse.jgit.transport.URIish;
import org.eclipse.jgit.transport.http.HttpConnection;
import org.eclipse.jgit.transport.http.JDKHttpConnectionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * The deadline of a transfer on the connections of JGit 8.0.0 {@code JDKHttpConnectionFactory} (GDR-CORE-7, SEC-A-1),
 * against a TLS server of the test's own that does what no Git server of the other tests does: it answers a
 * {@code GET} one octet at a time without an end and tells when the client has gone, and it never reads the body of a
 * {@code POST}. Its certificate is generated for the test and trusted for as long as the test runs.
 */
@Timeout(60)
@DisplayName("TransferDeadline: the connections of a transfer")
class TransferDeadlineTest {

    private static final Duration SHORT = Duration.ofMillis(400);

    private static final Duration LONG = Duration.ofMinutes(5);

    /** The pause between two octets of the endless answer. */
    private static final long PAUSE_MILLIS = 20;

    /** More than a socket of the host buffers, so a writer blocks when nobody reads. */
    private static final int MORE_THAN_BUFFERED = 256 * 1024 * 1024;

    /** The path whose reply starts slowly. */
    private static final String SLOW_HEAD = "/slow-head";

    /** How long the slow start of a reply takes: far beyond {@link #SHORT}, and short enough for a test to see its end. */
    private static final Duration SLOW_HEAD_TIME = Duration.ofSeconds(6);

    private ServerSocket server;

    private TrustedServerCertificate trusted;

    private final CountDownLatch stopped = new CountDownLatch(1);

    /** Counted down when the server could no longer write its answer: the client closed the connection. */
    private final CountDownLatch clientGone = new CountDownLatch(1);

    private final List<Socket> accepted = new CopyOnWriteArrayList<>();

    @BeforeEach
    void serve() throws IOException {
        var certificate = new HeldCertificate.Builder().addSubjectAlternativeName("localhost").build();
        server = new HandshakeCertificates.Builder().heldCertificate(certificate).build().sslContext()
                .getServerSocketFactory().createServerSocket(0);
        Thread.ofPlatform().daemon().name("endless-server").start(this::accept);
        // last, so that a failure above leaves the trust of the JVM as it was
        trusted = TrustedServerCertificate.trust(new HandshakeCertificates.Builder()
                .addTrustedCertificate(certificate.certificate()).build().sslContext());
    }

    @AfterEach
    void stop() throws IOException {
        if (trusted != null) {
            trusted.close();
        }
        stopped.countDown();
        if (server != null) {
            server.close();
        }
        for (Socket socket : accepted) {
            socket.close();
        }
    }

    private void accept() {
        while (!server.isClosed()) {
            try {
                Socket socket = server.accept();
                accepted.add(socket);
                Thread.ofPlatform().daemon().name("endless-answer").start(() -> answer(socket));
            } catch (IOException _) {
                // the test closed the server
                return;
            }
        }
    }

    /** Answers a {@code GET} without an end; holds a {@code POST} open without reading its body. */
    private void answer(Socket socket) {
        try {
            ((SSLSocket) socket).startHandshake();
            var reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
            String requestLine = reader.readLine();
            if (requestLine == null || requestLine.startsWith("POST")) {
                stopped.await();
                return;
            }
            OutputStream out = socket.getOutputStream();
            if (requestLine.contains(SLOW_HEAD)) {
                slowHead(out);
            }
            out.write("HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nTransfer-Encoding: chunked\r\n\r\n"
                    .getBytes(StandardCharsets.US_ASCII));
            while (!stopped.await(PAUSE_MILLIS, TimeUnit.MILLISECONDS)) {
                out.write("1\r\nx\r\n".getBytes(StandardCharsets.US_ASCII));
                out.flush();
            }
        } catch (IOException _) {
            clientGone.countDown();
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }

    /** Sends the start of a reply octet by octet, each well within any timeout per read, for {@link #SLOW_HEAD_TIME}. */
    private void slowHead(OutputStream out) throws IOException, InterruptedException {
        out.write("HTTP/1.1 200 OK\r\nX-Slow: ".getBytes(StandardCharsets.US_ASCII));
        long octets = SLOW_HEAD_TIME.toMillis() / PAUSE_MILLIS;
        for (long sent = 0; sent < octets && !stopped.await(PAUSE_MILLIS, TimeUnit.MILLISECONDS); sent++) {
            out.write('x');
            out.flush();
        }
        out.write("\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
        out.flush();
        stopped.await();
    }

    private URL url() throws IOException {
        return url("/endless");
    }

    private URL url(String path) throws IOException {
        return URI.create("https://localhost:" + server.getLocalPort() + path).toURL();
    }

    private HttpConnection open(TransferDeadline deadline, String method) throws IOException {
        HttpConnection connection = deadline.bound(new JDKHttpConnectionFactory(), new URIish(url())).create(url());
        connection.setRequestMethod(method);
        connection.setReadTimeout((int) LONG.toMillis());
        return connection;
    }

    private static void assertNoDeadlineThread() {
        assertEquals(List.of(), Thread.getAllStackTraces().keySet().stream()
                        .filter(thread -> TransferDeadline.THREAD_NAME.equals(thread.getName())).toList(),
                "the closed deadline leaves no thread");
    }

    private static void readToTheEnd(InputStream in) throws IOException {
        var buffer = new byte[64];
        while (in.read(buffer) >= 0) {
            // the answer has no end
        }
    }

    private static void writeMoreThanBuffered(OutputStream out) throws IOException {
        var block = new byte[64 * 1024];
        for (int written = 0; written < MORE_THAN_BUFFERED; written += block.length) {
            out.write(block);
        }
    }

    @Test
    @DisplayName("SEC-A-1: an answer without an end is read no further after the deadline, and the closed deadline leaves no connection")
    void endlessAnswerEndsAndItsConnectionIsClosed() throws Exception {
        TransferDeadline deadline = TransferDeadline.start(SHORT);
        HttpConnection connection = open(deadline, "GET");
        InputStream in = connection.getInputStream();

        assertThrows(IOException.class, () -> readToTheEnd(in), "the answer is read no further at the deadline");
        deadline.close();
        var factory = deadline.bound(new JDKHttpConnectionFactory(), new URIish(url()));
        URL url = url();

        assertAll(
                () -> assertTrue(deadline.ended(), "the deadline ended the transfer"),
                () -> assertTrue(clientGone.await(10, TimeUnit.SECONDS),
                        "the connection is closed: the server can write no more"),
                () -> assertThrows(TransferDeadline.DeadlinePassedException.class, () -> factory.create(url),
                        "no connection is opened after the deadline"),
                TransferDeadlineTest::assertNoDeadlineThread);
    }

    @Test
    @DisplayName("SEC-A-1: a reply whose first lines arrive octet by octet is ended at the deadline, within the one read JGit waits in")
    void slowReplyHeadEndsAtTheDeadline() throws Exception {
        long started = System.nanoTime();
        TransferDeadline deadline = TransferDeadline.start(SHORT);
        try (deadline) {
            HttpConnection connection = deadline.bound(new JDKHttpConnectionFactory(), new URIish(url())).create(url(SLOW_HEAD));
            connection.setRequestMethod("GET");
            connection.setReadTimeout((int) LONG.toMillis());

            assertThrows(IOException.class, connection::getResponseCode, "the reply is waited for no longer");
        }
        Duration took = Duration.ofNanos(System.nanoTime() - started);
        assertAll(
                () -> assertTrue(deadline.ended(), "the deadline ended the transfer"),
                () -> assertTrue(took.compareTo(SHORT) >= 0, "not before the deadline: " + took),
                () -> assertTrue(took.compareTo(SLOW_HEAD_TIME.dividedBy(2)) < 0, "at the deadline: " + took),
                TransferDeadlineTest::assertNoDeadlineThread);
    }

    @Test
    @DisplayName("SEC-A-1: a request the server does not read is ended at the deadline, although a write has no timeout")
    void blockedWriteEndsAtTheDeadline() throws Exception {
        long started = System.nanoTime();
        TransferDeadline deadline = TransferDeadline.start(SHORT);
        try (deadline) {
            HttpConnection connection = open(deadline, "POST");
            connection.setDoOutput(true);
            connection.setChunkedStreamingMode(0);
            OutputStream out = connection.getOutputStream();

            assertThrows(IOException.class, () -> writeMoreThanBuffered(out), "the blocked write is ended");
        }
        Duration took = Duration.ofNanos(System.nanoTime() - started);
        assertAll(
                () -> assertTrue(deadline.ended(), "the deadline ended the transfer"),
                () -> assertTrue(took.compareTo(SHORT) >= 0, "not before the deadline: " + took),
                () -> assertTrue(took.compareTo(Duration.ofSeconds(10)) < 0, "at the deadline: " + took),
                TransferDeadlineTest::assertNoDeadlineThread);
    }

    @Test
    @DisplayName("SEC-A-1: a transfer that ends before its deadline keeps its connection, and nothing is cancelled")
    void transferBeforeTheDeadlineKeepsItsConnection() throws Exception {
        TransferDeadline deadline = TransferDeadline.start(LONG);
        ProgressMonitor monitor = deadline.monitor();
        HttpConnection connection = open(deadline, "GET");
        InputStream in = connection.getInputStream();
        int first = in.read();

        deadline.close();

        assertAll(
                () -> assertEquals('x', first, "the answer is read"),
                () -> assertFalse(monitor.isCancelled(), "nothing is cancelled before the deadline"),
                () -> assertFalse(deadline.ended(), "the deadline did not end the transfer"),
                () -> assertFalse(deadline.cancelled(), "JGit was not told to cancel"),
                () -> assertEquals('x', in.read(), "the connection is still open after the deadline was closed"),
                TransferDeadlineTest::assertNoDeadlineThread);
    }

    @Test
    @DisplayName("SEC-A-1: after the deadline JGit is told to cancel, which also ends a transfer that opens no connection")
    void monitorCancelsAfterTheDeadline() {
        TransferDeadline deadline = TransferDeadline.start(Duration.ofNanos(1));
        try (deadline) {
            ProgressMonitor monitor = deadline.monitor();
            boolean before = deadline.cancelled();

            boolean cancelled = monitor.isCancelled();

            assertAll(
                    () -> assertFalse(before, "nothing is cancelled before JGit asks"),
                    () -> assertTrue(cancelled, "JGit is told to cancel"),
                    () -> assertTrue(deadline.cancelled(), "the deadline records the cancel"),
                    () -> assertTrue(deadline.ended(), "the deadline ended the transfer"),
                    () -> assertEquals(Duration.ofNanos(1), deadline.length(), "the length it was given"));
        }
    }
}
