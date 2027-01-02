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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import javax.net.ssl.SSLContext;


import de.cuioss.git.document.core.RepositoryOperations.GitFetchCommitInput;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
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
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.HttpConfig;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The credentials of the fetch of one pinned commit end to end (GDR-CORE-21): the JGit 8.0.0 HTTP transport talks to
 * a CUI MockWebServer over HTTPS on the loopback interface, under the host {@value #ADMITTED_HOST} the policy admits.
 * The server asks for HTTP Basic authentication ({@code 401}), answers a request with the expected credentials by a
 * {@code 302} to the same server under the host {@value #REDIRECT_HOST}, and answers any other credentials with
 * {@code 401} again.
 * <p>
 * JGit 8.0.0 {@code TransportHttp} drops its authentication method when a redirect names another host, and a
 * {@code 401} of that host would ask the provider again. The test asserts that no request is sent there. The server
 * records exactly the two requests to the admitted host, and the fetch ends {@link GitOutcome#REFUSED_BY_POLICY} naming
 * the host only.
 * <p>
 * The certificate and the configuration are those of {@link RedirectEndToEndTest}: the JVM trusts the generated
 * certificate for the duration of a test, and the redirect defaults stand in the configuration of the test's own cache
 * repository, under {@link HermeticGitConfiguration}.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@EnableMockWebServer(useHttps = true)
@ModuleDispatcher
@DisplayName("JGitRepositoryOperations.fetchCommit with credentials end to end (GDR-CORE-21)")
class CredentialEndToEndTest {

    /** The host the policy admits: the mock server's own name. */
    private static final String ADMITTED_HOST = "localhost";

    /** The host of the redirect target: the same server on the loopback interface, outside the policy. */
    private static final String REDIRECT_HOST = "127.0.0.1";

    private static final String AUTHORIZATION = "Authorization";

    /** The logger of the HTTP client of the JDK, which is no logger of the libraries. */
    private static final String JDK_HTTP_LOGGER = "sun.net.www.protocol.http.HttpURLConnection";

    /** The values asserted absent from details and log lines: distinct by construction. */
    private static final TypedGenerator<String> DISTINCT = GitGenerators.distinctTexts();

    /** The user and the password the server accepts. */
    private static final String USER = DISTINCT.next();

    private static final String PASSWORD = DISTINCT.next();

    /** The {@code Authorization} header of the accepted credentials. */
    private static final String ACCEPTED = basic(USER, PASSWORD);

    @TempDir
    Path temp;

    private final JGitRepositoryOperations operations = new JGitRepositoryOperations(RemotePolicy.localOnly());

    private Path cache;
    private String commit;

    private @Nullable TrustedServerCertificate trusted;

    @AfterEach
    void restoreTrust() {
        if (trusted != null) {
            trusted.close();
        }
    }

    @BeforeEach
    void createCache(MockWebServer server, SSLContext context) throws Exception {
        trusted = TrustedServerCertificate.trust(server, context);
        cache = temp.resolve(TestCommits.name() + ".git");
        assertTrue(operations.initCache(cache).isOk(), "the cache repository is initialised");
        try (Repository repository = new FileRepositoryBuilder().setGitDir(cache.toFile()).setMustExist(true)
                     .build()) {
            var config = repository.getConfig();
            config.setEnum(HttpConfig.HTTP, null, HttpConfig.FOLLOW_REDIRECTS_KEY,
                    HttpConfig.HttpRedirectMode.INITIAL);
            config.save();
        }
        commit = Generators.strings("0123456789abcdef", 40, 40).next();
    }

    /** The value of the {@code Authorization} header of HTTP Basic authentication (RFC 7617) for a user. */
    private static String basic(String user, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Asks for HTTP Basic authentication, redirects a request with the accepted credentials to the same path under
     * {@value #REDIRECT_HOST}, and refuses any other credentials.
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
                if (!ACCEPTED.equals(request.getHeaders().get(AUTHORIZATION))) {
                    return Optional.of(new MockResponse.Builder().code(401)
                            .addHeader("WWW-Authenticate", "Basic realm=\"git\"").build());
                }
                var location = "https://" + REDIRECT_HOST + ":" + request.getUrl().port() + request.getTarget();
                return Optional.of(new MockResponse.Builder().code(302).addHeader("Location", location).build());
            }

            @Override
            public Set<HttpMethodMapper> supportedMethods() {
                return Set.of(HttpMethodMapper.GET);
            }
        };
    }

    private static String repositoryUrl(MockWebServer server) {
        return "https://" + ADMITTED_HOST + ":" + server.getPort() + "/" + TestCommits.name() + ".git";
    }

    private GitResult<String> fetch(MockWebServer server, String url, @Nullable CredentialsProvider credentials) {
        var policy = RemotePolicy.httpsOrigin(URI.create("https://" + ADMITTED_HOST + ":" + server.getPort()));
        return operations.fetchCommit(new GitFetchCommitInput(cache, url, commit, policy, credentials));
    }

    private static List<RecordedRequest> requests(MockWebServer server) throws InterruptedException {
        List<RecordedRequest> requests = new ArrayList<>();
        for (int index = 0; index < server.getRequestCount(); index++) {
            requests.add(server.takeRequest());
        }
        return requests;
    }

    /**
     * Asserts that no log record of the libraries carries one of the secrets, at any level: every logger but the
     * JDK's own {@value #JDK_HTTP_LOGGER}, which writes the request headers of its HTTP client, the
     * {@code Authorization} header included, once it is enabled at debug level as this test enables every logger.
     */
    private static void assertNoSecretLogged(String... secrets) {
        // a copy: the threads of the mock server log while the records are read, and the handler's list is
        // synchronized for a copy, not for an iteration
        List<String> carrying = List.copyOf(TestLoggerFactory.getTestHandler().getRecords()).stream()
                .filter(logged -> !JDK_HTTP_LOGGER.equals(logged.getLoggerName()))
                .map(logged -> logged.getLoggerName() + ": " + logged.getMessage()
                        + Arrays.toString(logged.getParameters()) + logged.getThrown())
                .filter(line -> Arrays.stream(secrets).anyMatch(line::contains))
                .toList();
        assertEquals(List.of(), carrying, "no log record of the libraries carries a credential");
    }

    @Test
    @DisplayName("GDR-CORE-21: the credentials go to the host of the URL, and a redirect to another host is refused before a request is sent there")
    void redirectDoesNotCarryCredentials(MockWebServer server) throws Exception {
        var url = repositoryUrl(server);

        var result = fetch(server, url, new UsernamePasswordCredentialsProvider(USER, PASSWORD));

        var requests = requests(server);
        assertAll(
                () -> assertEquals(GitResult.of(GitOutcome.REFUSED_BY_POLICY,
                                "redirect to " + REDIRECT_HOST + " is outside the remote policy"), result,
                        "the redirect is refused by its host"),
                () -> assertEquals(2, requests.size(),
                        "the request that is asked for credentials and the one that carries them, no third"),
                () -> assertNull(requests.getFirst().getHeaders().get(AUTHORIZATION),
                        "the first request carries no credentials"),
                () -> assertEquals(ACCEPTED, requests.getLast().getHeaders().get(AUTHORIZATION),
                        "the second request carries the credentials of the input"),
                () -> assertTrue(requests.stream().allMatch(request -> ADMITTED_HOST.equals(request.getUrl().host())),
                        "every request went to the host of the URL"),
                () -> assertFalse(Objects.requireNonNull(result.detail()).contains(PASSWORD),
                        "the detail carries no credential"));
        assertNoSecretLogged(PASSWORD, ACCEPTED.substring("Basic ".length()));
    }

    @Test
    @DisplayName("GDR-CORE-21: credentials the remote refuses are CREDENTIALS_INVALID, and no part of them reaches the detail or a log line")
    void refusedCredentials(MockWebServer server) throws Exception {
        var url = repositoryUrl(server);
        var wrong = DISTINCT.next();

        var result = fetch(server, url, new UsernamePasswordCredentialsProvider(USER, wrong));

        var requests = requests(server);
        var detail = Objects.requireNonNull(result.detail(), "a refusal carries a detail");
        assertAll(
                () -> assertEquals(GitOutcome.CREDENTIALS_INVALID, result.outcome(), "the remote refuses them"),
                () -> assertTrue(detail.endsWith(": authentication refused"), "the detail names the refusal"),
                () -> assertFalse(detail.contains(wrong) || detail.contains(USER), "the detail carries no credential"),
                () -> assertTrue(requests.size() > 1, "the credentials were sent"),
                () -> assertTrue(requests.stream().allMatch(request -> ADMITTED_HOST.equals(request.getUrl().host())),
                        "every request went to the host of the URL"));
        assertNoSecretLogged(wrong, basic(USER, wrong).substring("Basic ".length()));
    }

    @Test
    @DisplayName("GDR-CORE-21: without credentials the fetch stays anonymous: a remote that asks for some is CREDENTIALS_INVALID after one request")
    void anonymous(MockWebServer server) throws Exception {
        var url = repositoryUrl(server);
        CredentialsProvider previous = CredentialsProvider.getDefault();
        CredentialsProvider.setDefault(new UsernamePasswordCredentialsProvider(USER, PASSWORD));
        try {
            var result = fetch(server, url, null);

            var requests = requests(server);
            assertAll(
                    () -> assertEquals(GitOutcome.CREDENTIALS_INVALID, result.outcome(),
                            "the remote asks for credentials and the input carries none"),
                    () -> assertEquals(1, requests.size(), "one request, not repeated with any credentials"),
                    () -> assertNull(requests.getFirst().getHeaders().get(AUTHORIZATION),
                            "the process-wide credentials provider is not used"));
        } finally {
            CredentialsProvider.setDefault(previous);
        }
    }

    @Test
    @DisplayName("GDR-CORE-21: user information in the URL is not sent beside the credentials of the input")
    void urlUserInformationIsNotSent(MockWebServer server) throws Exception {
        var urlUser = DISTINCT.next();
        var urlPassword = DISTINCT.next();
        var url = "https://" + urlUser + ":" + urlPassword + "@" + ADMITTED_HOST + ":" + server.getPort() + "/"
                + TestCommits.name() + ".git";

        var result = fetch(server, url, new UsernamePasswordCredentialsProvider(USER, PASSWORD));

        var requests = requests(server);
        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(), "the redirect is refused"),
                () -> assertEquals(List.of(ACCEPTED), requests.stream()
                                .map(request -> request.getHeaders().get(AUTHORIZATION)).filter(Objects::nonNull).toList(),
                        "the only credentials sent are those of the input"),
                () -> assertFalse(Objects.requireNonNull(result.detail()).contains(urlUser)
                        || result.detail().contains(urlPassword), "the detail carries no user information"));
    }
}
