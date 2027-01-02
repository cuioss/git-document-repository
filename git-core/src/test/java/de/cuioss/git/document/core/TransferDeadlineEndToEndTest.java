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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;
import java.util.logging.Level;
import java.util.logging.SimpleFormatter;
import java.util.zip.GZIPInputStream;
import javax.net.ssl.SSLContext;


import de.cuioss.git.document.core.JGitRepositoryOperations.ForeignDirectories;
import de.cuioss.git.document.core.RepositoryOperations.CloneInput;
import de.cuioss.git.document.core.RepositoryOperations.FetchInput;
import de.cuioss.git.document.core.RepositoryOperations.GitFetchCommitInput;
import de.cuioss.git.document.core.RepositoryOperations.PushInput;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import okio.Buffer;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.PacketLineOut;
import org.eclipse.jgit.transport.ReceivePack;
import org.eclipse.jgit.transport.RefAdvertiser;
import org.eclipse.jgit.transport.UploadPack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/**
 * The deadline of a whole transfer end to end (GDR-CORE-7, GDR-CORE-8, SEC-A-1): the JGit 8.0.0 HTTP transport talks to
 * a CUI MockWebServer over HTTPS that serves a repository as the servlets of {@code org.eclipse.jgit.http.server} do,
 * and, when told to, sends its advertisement {@value #SLOW_OCTETS} octets every {@value #SLOW_PERIOD_MILLIS}
 * milliseconds: far faster than {@link JGitRepositoryOperations#TRANSPORT_TIMEOUT_SECONDS}, which therefore never ends
 * the transfer, and for longer than the deadline the operations of the test are given.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@EnableMockWebServer(useHttps = true)
@ModuleDispatcher
@Timeout(60)
@DisplayName("JGitRepositoryOperations: the deadline of a whole transfer end to end")
class TransferDeadlineEndToEndTest {

    private static final String ADMITTED_HOST = "localhost";

    private static final String ORIGIN = "origin";

    private static final String UPLOAD_PACK = "git-upload-pack";

    private static final String RECEIVE_PACK = "git-receive-pack";

    private static final int SLOW_OCTETS = 2;

    private static final int SLOW_PERIOD_MILLIS = 100;

    /** The deadline of a transfer the slow server outlasts. */
    private static final Duration SHORT = Duration.ofMillis(500);

    /** A deadline no transfer of the tests reaches. */
    private static final Duration LONG = Duration.ofMinutes(5);

    /** Within this time a transfer of the deadline {@link #SHORT} has ended; the slow advertisement takes longer. */
    private static final Duration ENDED_WITHIN = Duration.ofSeconds(5);

    /** The time a stalling proxy keeps its reply incomplete, unless its client closes the connection before. */
    private static final Duration PROXY_STALLS = Duration.ofSeconds(20);

    @TempDir
    Path temp;

    private Repository served;

    private ObjectId servedCommit;

    private String branch;

    private volatile boolean slow;

    private TrustedServerCertificate trusted;

    @BeforeEach
    void serve(MockWebServer server, SSLContext context) throws IOException {
        served = new FileRepositoryBuilder().setGitDir(temp.resolve(TestCommits.name() + ".git").toFile()).setBare()
                .build();
        served.create(true);
        branch = Constants.R_HEADS + TestCommits.name();
        servedCommit = TestCommits.commitOn(served, branch);
        // last, so that a failure above leaves the trust of the JVM as it was
        trusted = TrustedServerCertificate.trust(server, context);
    }

    @AfterEach
    void close() {
        if (trusted != null) {
            trusted.close();
        }
        served.close();
    }

    /**
     * Serves the smart HTTP protocol of a fetch and of a push: the advertisement of {@code info/refs}, slow when the
     * test says so, and the two services.
     *
     * @return the dispatcher of the mock server
     */
    ModuleDispatcherElement getModuleDispatcher() {
        return new ModuleDispatcherElement() {

            @Override
            public String getBaseUrl() {
                return "/";
            }

            @Override
            public Optional<MockResponse> handleGet(RecordedRequest request) {
                String service = String.valueOf(request.getUrl().queryParameter("service"));
                var out = new ByteArrayOutputStream();
                try {
                    var lines = new PacketLineOut(out);
                    lines.writeString("# service=" + service + "\n");
                    lines.end();
                    var advertiser = new RefAdvertiser.PacketLineOutRefAdvertiser(lines);
                    if (RECEIVE_PACK.equals(service)) {
                        new ReceivePack(served).sendAdvertisedRefs(advertiser);
                    } else {
                        new UploadPack(served).sendAdvertisedRefs(advertiser);
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                var response = new MockResponse.Builder().code(200)
                        .addHeader("Content-Type", "application/x-" + service + "-advertisement")
                        .body(new Buffer().write(out.toByteArray()));
                if (slow) {
                    response.throttleBody(SLOW_OCTETS, SLOW_PERIOD_MILLIS, TimeUnit.MILLISECONDS);
                }
                return Optional.of(response.build());
            }

            @Override
            public Optional<MockResponse> handlePost(RecordedRequest request) {
                boolean receive = request.getUrl().encodedPath().endsWith(RECEIVE_PACK);
                var out = new ByteArrayOutputStream();
                try (InputStream body = body(request)) {
                    if (receive) {
                        var receivePack = new ReceivePack(served);
                        receivePack.setBiDirectionalPipe(false);
                        receivePack.receive(body, out, null);
                    } else {
                        var uploadPack = new UploadPack(served);
                        uploadPack.setBiDirectionalPipe(false);
                        uploadPack.upload(body, out, null);
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                return Optional.of(new MockResponse.Builder().code(200)
                        .addHeader("Content-Type",
                                "application/x-" + (receive ? RECEIVE_PACK : UPLOAD_PACK) + "-result")
                        .body(new Buffer().write(out.toByteArray())).build());
            }

            @Override
            public Set<HttpMethodMapper> supportedMethods() {
                return Set.of(HttpMethodMapper.GET, HttpMethodMapper.POST);
            }
        };
    }

    private static InputStream body(RecordedRequest request) throws IOException {
        var raw = new ByteArrayInputStream(request.getBody() == null ? new byte[0] : request.getBody().toByteArray());
        return "gzip".equals(request.getHeaders().get("Content-Encoding")) ? new GZIPInputStream(raw) : raw;
    }

    private static RemotePolicy policy(MockWebServer server) {
        return RemotePolicy.httpsOrigin(URI.create("https://" + ADMITTED_HOST + ":" + server.getPort()));
    }

    private static JGitRepositoryOperations operations(MockWebServer server, Duration deadline) {
        return new JGitRepositoryOperations(policy(server), ForeignDirectories.REFUSED, OwnDirectory.FILE_SYSTEM,
                deadline, deadline);
    }

    private static String url(MockWebServer server) {
        return "https://" + ADMITTED_HOST + ":" + server.getPort() + "/" + TestCommits.name() + ".git";
    }

    /** The detail of a transfer to a remote the deadline {@link #SHORT} ended. */
    private static String pastDeadline(String target) {
        return target + JGitRepositoryOperations.PAST_DEADLINE + SHORT;
    }

    /** The WARN records that contain the text, counted on a copy: the threads of the server may still log. */
    private static long warnings(String text) {
        return List.copyOf(TestLoggerFactory.getTestHandler().getRecords()).stream()
                .filter(logged -> Level.WARNING.equals(logged.getLevel()))
                .filter(logged -> new SimpleFormatter().formatMessage(logged).contains(text)).count();
    }

    private static void assertNoDeadlineThread() {
        assertEquals(List.of(), Thread.getAllStackTraces().keySet().stream()
                        .filter(thread -> TransferDeadline.THREAD_NAME.equals(thread.getName())).toList(),
                "no thread of a deadline is left");
    }

    private static void assertEndedAtDeadline(GitResult<?> result, String target, long startedNanos) {
        Duration took = Duration.ofNanos(System.nanoTime() - startedNanos);
        assertAll(
                () -> assertEquals(GitResult.of(GitOutcome.UNREACHABLE, pastDeadline(target)), result,
                        "the deadline ends the transfer as UNREACHABLE, naming the remote and the deadline"),
                () -> assertTrue(took.compareTo(SHORT) >= 0, "not before the deadline: " + took),
                () -> assertTrue(took.compareTo(ENDED_WITHIN) < 0, "at the deadline, not at the end of the slow "
                        + "advertisement: " + took),
                () -> assertEquals(1, warnings("GIT_CORE-107"), "the ended transfer is logged once"),
                () -> assertEquals(1, warnings(pastDeadline(target)), "naming the remote and the deadline"),
                TransferDeadlineEndToEndTest::assertNoDeadlineThread);
    }

    @Test
    @DisplayName("SEC-A-1: a fetch from a server that keeps sending slowly ends UNREACHABLE at the deadline, with one WARN")
    void fetchEndsAtTheDeadline(MockWebServer server, @LocalRepository Repository client) throws Exception {
        String url = url(server);
        TestCommits.addRemote(client, ORIGIN, url);
        slow = true;
        long started = System.nanoTime();

        var result = operations(server, SHORT).fetch(FetchInput.builder().root(client.getDirectory().toPath())
                .remote(ORIGIN).refSpecs(JGitRepositoryOperations.MIRROR_FETCH_REF_SPECS).build());

        assertEndedAtDeadline(result, "remote " + ORIGIN + " (" + url + ")", started);
        assertNull(client.exactRef(branch), "nothing was fetched");
    }

    @Test
    @DisplayName("SEC-A-1: a push to a server that keeps sending slowly ends UNREACHABLE at the deadline, with one WARN")
    void pushEndsAtTheDeadline(MockWebServer server, @LocalRepository Repository client) throws Exception {
        String url = url(server);
        TestCommits.addRemote(client, ORIGIN, url);
        String ref = Constants.R_HEADS + TestCommits.name();
        TestCommits.commitOn(client, ref);
        slow = true;
        long started = System.nanoTime();

        var result = operations(server, SHORT).push(PushInput.builder().root(client.getDirectory().toPath())
                .remote(ORIGIN).localRef(ref).remoteRef(ref).build());

        assertEndedAtDeadline(result, "remote " + ORIGIN + " (" + url + ")", started);
        assertNull(served.exactRef(ref), "nothing was pushed");
    }

    @Test
    @DisplayName("SEC-A-1: the fetch of a clone ended at the deadline leaves neither the clone nor a staging directory")
    void cloneEndsAtTheDeadline(MockWebServer server) throws Exception {
        String url = url(server);
        Path parent = Files.createDirectory(temp.resolve(TestCommits.name()));
        Path gitDir = parent.resolve(TestCommits.name() + ".git");
        slow = true;
        long started = System.nanoTime();

        var result = operations(server, SHORT).cloneIfMissing(CloneInput.builder().gitDir(gitDir).url(url).pushRefSpecs(List.of()).build());

        assertEndedAtDeadline(result, url, started);
        try (var entries = Files.list(parent)) {
            assertEquals(List.of(), entries.toList(), "neither the clone nor its staging directory exists");
        }
    }

    @Test
    @DisplayName("SEC-A-1: a fetchCommit ended at the deadline leaves the commit without a pin")
    void fetchCommitEndsAtTheDeadline(MockWebServer server) throws Exception {
        String url = url(server);
        Path cache = temp.resolve(TestCommits.name() + ".git");
        var operations = operations(server, SHORT);
        assertTrue(operations.initCache(cache).isOk(), "the cache repository is initialised");
        slow = true;
        long started = System.nanoTime();

        var result = operations.fetchCommit(GitFetchCommitInput.builder().cache(cache).url(url)
                .commit(servedCommit.name()).policy(policy(server)).build());

        assertEndedAtDeadline(result, url, started);
        try (Repository cached = new FileRepositoryBuilder().setGitDir(cache.toFile()).setMustExist(true).build()) {
            assertNull(cached.exactRef(JGitRepositoryOperations.PINNED_REFS + servedCommit.name()),
                    "the commit has no pin");
        }
    }

    /**
     * A proxy that accepts the {@code CONNECT} request of an HTTPS connection and never completes its reply: after the
     * status line it sends one octet of a header line every {@value #SLOW_PERIOD_MILLIS} milliseconds, until its
     * client closes the connection or {@link #PROXY_STALLS} has passed, far beyond {@link #ENDED_WITHIN}.
     */
    private static final class StallingProxy implements AutoCloseable {

        private final ServerSocket listening;

        private final Thread serving;

        private final AtomicBoolean asked = new AtomicBoolean();

        StallingProxy() throws IOException {
            listening = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
            serving = Thread.ofPlatform().daemon().start(this::serve);
        }

        Proxy proxy() {
            return new Proxy(Proxy.Type.HTTP, listening.getLocalSocketAddress());
        }

        boolean asked() {
            return asked.get();
        }

        private void serve() {
            try (Socket client = listening.accept()) {
                var in = client.getInputStream();
                var head = new StringBuilder();
                while (!head.toString().endsWith("\r\n\r\n")) {
                    int octet = in.read();
                    if (octet < 0) {
                        return;
                    }
                    head.append((char) octet);
                }
                asked.set(head.toString().startsWith("CONNECT "));
                var out = client.getOutputStream();
                out.write("HTTP/1.1 200 Connection established\r\nX-Stall: ".getBytes(StandardCharsets.US_ASCII));
                out.flush();
                long end = System.nanoTime() + PROXY_STALLS.toNanos();
                while (System.nanoTime() - end < 0 && !Thread.currentThread().isInterrupted()) {
                    out.write('a');
                    out.flush();
                    LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(SLOW_PERIOD_MILLIS));
                }
            } catch (IOException _) {
                // the client closed the connection, or the proxy was closed
            }
        }

        @Override
        public void close() throws IOException {
            listening.close();
            serving.interrupt();
        }
    }

    @Test
    @DisplayName("SEC-A-1: a fetch through an HTTPS proxy that never completes its CONNECT reply ends UNREACHABLE at the deadline")
    void fetchThroughAStallingProxyEndsAtTheDeadline(MockWebServer server, @LocalRepository Repository client)
            throws Exception {
        String url = url(server);
        TestCommits.addRemote(client, ORIGIN, url);
        ProxySelector before = ProxySelector.getDefault();
        try (var proxy = new StallingProxy()) {
            // JGit 8.0.0 TransportHttp takes the selector of the JVM when it is created
            ProxySelector.setDefault(new ProxySelector() {

                @Override
                public List<Proxy> select(URI uri) {
                    return List.of(proxy.proxy());
                }

                @Override
                public void connectFailed(URI uri, SocketAddress address, IOException failure) {
                    // nothing to record
                }
            });
            long started = System.nanoTime();

            var result = operations(server, SHORT).fetch(FetchInput.builder().root(client.getDirectory().toPath())
                    .remote(ORIGIN).refSpecs(JGitRepositoryOperations.MIRROR_FETCH_REF_SPECS).build());

            assertEndedAtDeadline(result, "remote " + ORIGIN + " (" + url + ")", started);
            assertTrue(proxy.asked(), "the proxy was asked to connect");
        } finally {
            ProxySelector.setDefault(before);
        }
        assertNull(client.exactRef(branch), "nothing was fetched");
    }

    @Test
    @DisplayName("SEC-A-1: a transfer that ends before its deadline is not touched: fetch, push, clone and fetchCommit are OK, and no thread is left")
    void transfersBeforeTheDeadlineAreNotTouched(MockWebServer server, @LocalRepository Repository client)
            throws Exception {
        String url = url(server);
        TestCommits.addRemote(client, ORIGIN, url);
        String pushed = Constants.R_HEADS + TestCommits.name();
        ObjectId pushedCommit = TestCommits.commitOn(client, pushed);
        Path gitDir = temp.resolve(TestCommits.name()).resolve(TestCommits.name() + ".git");
        Path cache = temp.resolve(TestCommits.name() + ".git");
        var operations = operations(server, LONG);
        assertTrue(operations.initCache(cache).isOk(), "the cache repository is initialised");

        var fetched = operations.fetch(FetchInput.builder().root(client.getDirectory().toPath()).remote(ORIGIN)
                .refSpecs(JGitRepositoryOperations.MIRROR_FETCH_REF_SPECS).build());
        var push = operations.push(PushInput.builder().root(client.getDirectory().toPath()).remote(ORIGIN)
                .localRef(pushed).remoteRef(pushed).build());
        var cloned = operations.cloneIfMissing(CloneInput.builder().gitDir(gitDir).url(url).pushRefSpecs(List.of()).build());
        var commit = operations.fetchCommit(GitFetchCommitInput.builder().cache(cache).url(url)
                .commit(servedCommit.name()).policy(policy(server)).build());

        assertAll(
                () -> assertEquals(GitOutcome.OK, fetched.outcome(), "fetch: " + fetched.detail()),
                () -> assertEquals(servedCommit, client.exactRef(branch).getObjectId(), "the branch was fetched"),
                () -> assertEquals(GitOutcome.OK, push.outcome(), "push: " + push.detail()),
                () -> assertNotNull(served.exactRef(pushed), "the branch was pushed"),
                () -> assertEquals(pushedCommit, served.exactRef(pushed).getObjectId(), "the pushed commit"),
                () -> assertEquals(GitOutcome.OK, cloned.outcome(), "clone: " + cloned.detail()),
                () -> assertTrue(Files.isDirectory(gitDir.resolve("objects")), "the clone exists"),
                () -> assertEquals(GitResult.ok(servedCommit.name()), commit, "fetchCommit"),
                () -> assertEquals(0, warnings("GIT_CORE-107"), "no transfer is logged as ended"),
                TransferDeadlineEndToEndTest::assertNoDeadlineThread);
    }
}
